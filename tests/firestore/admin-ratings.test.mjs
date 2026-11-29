// Rules checks for the S19 Ratings tab (US 03.09.01): an admin can list and delete any rating;
// another entrant cannot delete someone else's rating.
import { readFileSync } from 'node:fs';
import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { collection, deleteDoc, deleteField, doc, getDocs, setDoc, serverTimestamp, setLogLevel, updateDoc } from 'firebase/firestore';

const endpoint = process.env.FIRESTORE_EMULATOR_HOST;
assert.ok(endpoint, 'Set FIRESTORE_EMULATOR_HOST to run the rules tests.');
const [host, port] = endpoint.split(':');
const rules = readFileSync(new URL('../../firestore.rules', import.meta.url), 'utf8');
let environment;
setLogLevel('silent');

async function seed(path, data) {
  await environment.withSecurityRulesDisabled(context => setDoc(doc(context.firestore(), path), data));
}

function profile(role) {
  return { name: role, email: '', phone: '', role, photoId: null, notificationsEnabled: true, fcmToken: null,
    disabled: false, createdAt: serverTimestamp(), updatedAt: serverTimestamp() };
}

const db = uid => environment.authenticatedContext(uid).firestore();

before(async () => {
  environment = await initializeTestEnvironment({
    projectId: `demo-admin-ratings-${process.pid}`,
    firestore: { host, port: Number(port), rules },
  });
  await seed('users/admin', profile('admin'));
  await seed('users/rater', profile('user'));
  await seed('users/other', profile('user'));
  for (const id of ['camp_rater', 'camp_other']) {
    const [campsiteId, userId] = id.split('_');
    await seed(`ratings/${id}`, { campsiteId, userId, score: 1, createdAt: serverTimestamp(), updatedAt: serverTimestamp() });
  }
});

after(async () => { if (environment) await environment.cleanup(); });

test('an admin can list every rating and delete one', async () => {
  const snapshot = await assertSucceeds(getDocs(collection(db('admin'), 'ratings')));
  assert.equal(snapshot.size, 2);
  await assertSucceeds(deleteDoc(doc(db('admin'), 'ratings/camp_rater')));
});

test("another entrant cannot delete someone else's rating", async () => {
  await seed('ratings/camp_rater2', { campsiteId: 'camp', userId: 'rater', score: 2, createdAt: serverTimestamp(), updatedAt: serverTimestamp() });
  await assertFails(deleteDoc(doc(db('other'), 'ratings/camp_rater2')));
});

test('an admin can remove only a review; other edits by the admin are refused', async () => {
  await seed('ratings/camp_reviewer', { campsiteId: 'camp', userId: 'reviewer', score: 4, review: 'Spam link',
    createdAt: serverTimestamp(), updatedAt: serverTimestamp() });
  const ref = doc(db('admin'), 'ratings/camp_reviewer');
  await assertFails(updateDoc(ref, { score: 1, updatedAt: serverTimestamp() }));
  await assertFails(updateDoc(ref, { review: 'Edited by admin', updatedAt: serverTimestamp() }));
  await assertSucceeds(updateDoc(ref, { review: deleteField(), updatedAt: serverTimestamp() }));
  await assertFails(updateDoc(doc(db('other'), 'ratings/camp_reviewer'), { review: deleteField(), updatedAt: serverTimestamp() }));
});
