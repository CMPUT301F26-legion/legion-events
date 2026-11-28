/*
 * Purpose: Verify one-time written reviews alongside existing rating permissions (US 01.13.02).
 * Role: Firestore emulator integration tests using authenticated SDK clients and the checked-in rules.
 * Outstanding issues: Completed-stay eligibility is enforced by the app repository.
 */
import { readFileSync } from 'node:fs';
import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { doc, getDoc, setDoc, updateDoc, deleteDoc, deleteField, runTransaction,
  serverTimestamp, setLogLevel } from 'firebase/firestore';

const [host, port] = (process.env.FIRESTORE_EMULATOR_HOST ?? '').split(':');
assert.ok(['127.0.0.1', 'localhost'].includes(host), 'Use a local Firestore emulator.');
let environment;
setLogLevel('silent');

/** Creates an ordinary authenticated client subject to the review rules. */
function client(uid = 'alice') { return environment.authenticatedContext(uid).firestore(); }

/** Provides a score-only document or a rating containing a one-time review. */
function rating(campsiteId, review) {
  return { campsiteId, userId: 'alice', score: 4, createdAt: serverTimestamp(), updatedAt: serverTimestamp(),
    ...(review === undefined ? {} : { review }) };
}

/** Seeds an isolated active campsite and returns Alice's schema-defined rating reference. */
async function fixture(id) {
  await environment.withSecurityRulesDisabled(c => setDoc(doc(c.firestore(), `campsites/${id}`), {
    ownerId: 'owner', active: true,
  }));
  return doc(client(), `ratings/${id}_alice`);
}

before(async () => {
  environment = await initializeTestEnvironment({ projectId: `demo-campsite-reviews-${process.pid}`, firestore: {
    host, port: Number(port), rules: readFileSync(new URL('../../firestore.rules', import.meta.url), 'utf8'),
  } });
  await environment.withSecurityRulesDisabled(async c => {
    for (const uid of ['alice', 'bob', 'admin', 'disabled']) await setDoc(doc(c.firestore(), `users/${uid}`), {
      role: uid === 'admin' ? 'admin' : 'user', disabled: uid === 'disabled',
    });
  });
});
after(async () => { await environment?.cleanup(); });

test('a rating can include a multiline review that active users can read', async () => {
  const reference = await fixture('new-review');
  await assertSucceeds(setDoc(reference, rating('new-review', 'Quiet campsite.\nLovely trails.')));
  const saved = await assertSucceeds(getDoc(doc(client('bob'), reference.path)));
  assert.equal(saved.data().review, 'Quiet campsite.\nLovely trails.');
});

test('legacy scores can be updated and receive a review later without changing creation time', async () => {
  const reference = await fixture('legacy');
  await assertSucceeds(setDoc(reference, rating('legacy')));
  const createdAt = (await getDoc(reference)).data().createdAt;
  await assertSucceeds(updateDoc(reference, { score: 3, updatedAt: serverTimestamp() }));
  await assertSucceeds(updateDoc(reference, { review: 'Would visit again.', updatedAt: serverTimestamp() }));
  await assertSucceeds(updateDoc(reference, { score: 5, updatedAt: serverTimestamp() }));
  const saved = (await getDoc(reference)).data();
  assert.equal(saved.review, 'Would visit again.');
  assert.ok(saved.createdAt.isEqual(createdAt));
});

test('authors cannot replace, remove, or delete a posted review', async () => {
  const reference = await fixture('immutable');
  await setDoc(reference, rating('immutable', 'Original review'));
  for (const review of ['Replacement', '', null, deleteField()]) {
    await assertFails(updateDoc(reference, { review, updatedAt: serverTimestamp() }));
  }
  await assertFails(setDoc(reference, rating('immutable')));
  await assertFails(deleteDoc(reference));
  assert.equal((await getDoc(reference)).data().review, 'Original review');
  await assertSucceeds(deleteDoc(doc(client('admin'), reference.path)));
});

test('blank, oversized, non-text, and forged reviews are rejected', async () => {
  const reference = await fixture('invalid');
  for (const review of ['', ' \n\t ', 'x'.repeat(2001), null, 42]) {
    await assertFails(setDoc(reference, rating('invalid', review)));
  }
  await assertFails(setDoc(doc(client('bob'), reference.path), rating('invalid', 'Forged')));
  await assertFails(setDoc(doc(client(), 'ratings/another-key'), rating('invalid', 'Wrong key')));
  await assertFails(setDoc(reference, { ...rating('invalid', 'Bad score'), score: 6 }));
  await assertSucceeds(setDoc(reference, rating('invalid', 'x'.repeat(2000))));
  await assertFails(updateDoc(doc(client('bob'), reference.path), { review: 'Taken over', updatedAt: serverTimestamp() }));
  await assertFails(updateDoc(doc(client('disabled'), reference.path), { review: 'Blocked', updatedAt: serverTimestamp() }));
});

test('concurrent transactions leave exactly one posted review', async () => {
  const reference = await fixture('concurrent');
  await setDoc(reference, rating('concurrent'));
  const submit = text => {
    const db = client();
    return runTransaction(db, async transaction => {
      const ref = doc(db, reference.path);
      assert.equal((await transaction.get(ref)).data().review, undefined, 'Review already posted');
      transaction.update(ref, { review: text, updatedAt: serverTimestamp() });
    });
  };
  const results = await Promise.allSettled([submit('First device'), submit('Second device')]);
  assert.equal(results.filter(result => result.status === 'fulfilled').length, 1);
  assert.ok(['First device', 'Second device'].includes((await getDoc(reference)).data().review));
});
