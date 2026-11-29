// Rules checks for US 02.12.01: a campsite owner opens a private thread only with an entrant
// who has a requested or confirmed booking at that owner's campsite.
import { readFileSync } from 'node:fs';
import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { doc, setDoc, serverTimestamp, setLogLevel } from 'firebase/firestore';

const endpoint = process.env.FIRESTORE_EMULATOR_HOST;
assert.ok(endpoint, 'Set FIRESTORE_EMULATOR_HOST to run the rules tests.');
const [host, port] = endpoint.split(':');
const rules = readFileSync(new URL('../../firestore.rules', import.meta.url), 'utf8');
let environment;
setLogLevel('silent');

async function seed(path, data) {
  await environment.withSecurityRulesDisabled(context => setDoc(doc(context.firestore(), path), data));
}

function profile() {
  return { name: 'Test', email: '', phone: '', role: 'user', photoId: null, notificationsEnabled: true, fcmToken: null,
    disabled: false, createdAt: serverTimestamp(), updatedAt: serverTimestamp() };
}

/** The booking fields the rule reads; the rest of the reservation schema is not involved. */
function booking(status, overrides = {}) {
  return { userId: 'entrant', ownerId: 'owner', campsiteId: 'camp', lotteryId: 'L1', status, ...overrides };
}

/** A thread the owner starts about one booking. */
function thread(reservationId, overrides = {}) {
  return { campsiteId: 'camp', lotteryId: null, reservationId, entrantId: 'entrant', ownerId: 'owner', lastMessage: '',
    createdAt: serverTimestamp(), updatedAt: serverTimestamp(), ...overrides };
}

const db = uid => environment.authenticatedContext(uid).firestore();

before(async () => {
  environment = await initializeTestEnvironment({
    projectId: `demo-owner-messages-${process.pid}`,
    firestore: { host, port: Number(port), rules },
  });
  for (const uid of ['owner', 'entrant', 'other', 'owner2']) await seed(`users/${uid}`, profile());
  await seed('campsites/camp', { ownerId: 'owner', active: true });
  await seed('campsites/camp2', { ownerId: 'owner2', active: true });
  await seed('reservations/requested', booking('requested'));
  await seed('reservations/confirmed', booking('confirmed'));
  await seed('reservations/cancelled', booking('cancelled'));
  await seed('reservations/rejected', booking('rejected'));
  await seed('reservations/theirs', booking('confirmed', { ownerId: 'owner2', campsiteId: 'camp2' }));
});

after(async () => { if (environment) await environment.cleanup(); });

test('an owner can message an entrant with a requested or confirmed booking, who can reply', async () => {
  await assertSucceeds(setDoc(doc(db('owner'), 'conversations/t1'), thread('requested')));
  await assertSucceeds(setDoc(doc(db('owner'), 'conversations/t2'), thread('confirmed')));
  await assertSucceeds(setDoc(doc(db('owner'), 'messages/m1'), { conversationId: 't2', senderId: 'owner', receiverId: 'entrant',
    text: 'Gate code is 1234', read: false, createdAt: serverTimestamp(), updatedAt: serverTimestamp() }));
  await assertSucceeds(setDoc(doc(db('entrant'), 'messages/m2'), { conversationId: 't2', senderId: 'entrant', receiverId: 'owner',
    text: 'Thanks', read: false, createdAt: serverTimestamp(), updatedAt: serverTimestamp() }));
});

test('an owner cannot message without a current booking at their campsite', async () => {
  const owner = db('owner');
  await assertFails(setDoc(doc(owner, 'conversations/x1'), thread(null)));
  await assertFails(setDoc(doc(owner, 'conversations/x2'), thread('cancelled')));
  await assertFails(setDoc(doc(owner, 'conversations/x3'), thread('rejected')));
  await assertFails(setDoc(doc(owner, 'conversations/x4'), thread('missing')));
  await assertFails(setDoc(doc(owner, 'conversations/x5'), thread('confirmed', { entrantId: 'other' })));
  await assertFails(setDoc(doc(owner, 'conversations/x6'), thread('theirs', { campsiteId: 'camp2' })));
});

test('nobody else can open a thread on an owner\'s behalf', async () => {
  await assertFails(setDoc(doc(db('owner2'), 'conversations/y1'), thread('theirs', { campsiteId: 'camp2', ownerId: 'owner' })));
  await assertFails(setDoc(doc(db('other'), 'conversations/y2'), thread('confirmed')));
  await assertFails(setDoc(doc(db('other'), 'conversations/y3'), thread('confirmed', { entrantId: 'other' })));
});

test('entrants can still start their own thread', async () => {
  await assertSucceeds(setDoc(doc(db('entrant'), 'conversations/z1'), thread(null)));
  await assertSucceeds(setDoc(doc(db('entrant'), 'conversations/z2'), thread('confirmed')));
});
