// Lotteries that offer several owners' campsites (US 02.04.08). Synthetic emulator data only.
import { readFileSync } from 'node:fs';
import { before, after, test } from 'node:test';
import assert from 'node:assert/strict';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { doc, getDoc, runTransaction, setDoc, updateDoc, writeBatch, serverTimestamp, Timestamp,
  setLogLevel } from 'firebase/firestore';
const [host, port] = (process.env.FIRESTORE_EMULATOR_HOST ?? '').split(':');
assert.ok(['127.0.0.1', 'localhost'].includes(host), 'Set FIRESTORE_EMULATOR_HOST to a local emulator.');
let env, sequence = 0;
const minute = 60_000, day = 86_400_000;
const tomorrow = (Math.floor(Date.now() / day) + 1) * day;
const nights = [0, 1].map(i => new Date(tomorrow + i * day).toISOString().slice(0, 10));
const at = offset => Timestamp.fromMillis(Date.now() + offset);
const db = uid => env.authenticatedContext(uid).firestore();
const seed = (path, data) => env.withSecurityRulesDisabled(c => setDoc(doc(c.firestore(), path), data));
const update = (uid, id, fields) => updateDoc(doc(db(uid), `lotteries/${id}`), { ...fields, updatedAt: serverTimestamp() });
setLogLevel('silent');

before(async () => {
  env = await initializeTestEnvironment({ projectId: `demo-multi-owner-${process.pid}`, firestore: {
    host, port: Number(port), rules: readFileSync(new URL('../../firestore.rules', import.meta.url), 'utf8'),
  } });
  for (const uid of ['host', 'co', 'other', 'entrant']) await seed(`users/${uid}`, { disabled: false, role: 'user' });
  const sites = { hostCamp: 'host', hostCamp2: 'host', coCamp: 'co', coCamp2: 'co', coInactive: 'co', otherCamp: 'other' };
  for (const [id, ownerId] of Object.entries(sites)) {
    await seed(`campsites/${id}`, { ownerId, active: id !== 'coInactive', maxGuests: 4, pricePerNight: 1500,
      availableNights: nights });
  }
});
after(async () => { await env?.cleanup(); });

/** A host's lottery before registration opens, inviting the co-owner's campsite. */
function lottery(fields = {}) {
  return { ownerId: 'host', campsiteIds: ['hostCamp'], registrationStartAt: at(day), registrationEndAt: at(10 * day),
    bookingStartAt: at(20 * day), bookingEndAt: at(30 * day), winnerCount: 1, waitlistLimit: 50, entrantCount: 0,
    status: 'open', winnersDrawn: false, ownerIds: ['host'], invitedCampsiteIds: ['coCamp'],
    createdAt: serverTimestamp(), updatedAt: serverTimestamp(), ...fields };
}
async function seeded(fields = {}) {
  const id = `shared-${++sequence}`;
  await seed(`lotteries/${id}`, lottery(fields));
  return id;
}
const accepted = { campsiteIds: ['hostCamp', 'coCamp'], ownerIds: ['host', 'co'], invitedCampsiteIds: [] };

test('a host creates a lottery from their own campsites and invites other owners\' campsites', async () => {
  const create = fields => setDoc(doc(db('host'), `lotteries/new-${++sequence}`), lottery(fields));
  await assertSucceeds(create());
  const legacy = lottery();
  delete legacy.ownerIds;
  delete legacy.invitedCampsiteIds;
  await assertSucceeds(setDoc(doc(db('host'), `lotteries/legacy-${++sequence}`), legacy));
  await assertFails(create({ campsiteIds: ['hostCamp', 'coCamp'], invitedCampsiteIds: [] }));
  await assertFails(create({ ownerIds: ['host', 'co'] }));
  await assertFails(create({ invitedCampsiteIds: ['hostCamp2'] }));
  await assertFails(create({ invitedCampsiteIds: ['coInactive'] }));
  await assertFails(create({ invitedCampsiteIds: ['coCamp', 'coCamp'] }));
  await assertFails(create({ invitedCampsiteIds: ['hostCamp'] }));
  await assertFails(setDoc(doc(db('co'), `lotteries/forged-${++sequence}`), lottery()));
});

test('an invited owner accepts their own campsite and joins the lottery owners', async () => {
  const id = await seeded({ invitedCampsiteIds: ['coCamp', 'otherCamp'] });
  const acceptCo = { campsiteIds: ['hostCamp', 'coCamp'], invitedCampsiteIds: ['otherCamp'], ownerIds: ['host', 'co'] };
  await assertFails(update('other', id, { ...acceptCo, ownerIds: ['host', 'other'] }));
  await assertFails(update('co', id, { ...acceptCo, ownerIds: ['host'] }));
  await assertFails(update('co', id, { ...acceptCo, winnerCount: 2 }));
  await assertFails(update('co', id, { ...acceptCo, campsiteIds: ['hostCamp', 'coCamp2'] }));
  await assertSucceeds(update('co', id, acceptCo));
  const saved = (await getDoc(doc(db('co'), `lotteries/${id}`))).data();
  assert.deepEqual(saved.campsiteIds, ['hostCamp', 'coCamp']);
  assert.deepEqual(saved.ownerIds, ['host', 'co']);
  assert.deepEqual(saved.invitedCampsiteIds, ['otherCamp']);
  await assertSucceeds(update('other', id, { invitedCampsiteIds: [] }));
});

test('acceptance closes once entrants join, registration ends, or winners are drawn', async () => {
  const acceptCo = { campsiteIds: ['hostCamp', 'coCamp'], invitedCampsiteIds: [], ownerIds: ['host', 'co'] };
  await assertFails(update('co', await seeded({ registrationStartAt: at(-day), entrantCount: 1 }), acceptCo));
  await assertFails(update('co', await seeded({ registrationStartAt: at(-2 * day), registrationEndAt: at(-minute) }), acceptCo));
  await assertFails(update('co', await seeded({ registrationStartAt: at(-day), winnersDrawn: true }), acceptCo));
});

test('only the invited owner declines, and only their own invitation', async () => {
  const id = await seeded({ invitedCampsiteIds: ['coCamp', 'otherCamp'] });
  await assertFails(update('co', id, { invitedCampsiteIds: ['coCamp'] }));
  await assertFails(update('entrant', id, { invitedCampsiteIds: ['otherCamp'] }));
  await assertSucceeds(update('co', id, { invitedCampsiteIds: ['otherCamp'] }));
});

test('the host keeps ownerIds equal to the offered campsites\' owners', async () => {
  const id = await seeded(accepted);
  await assertSucceeds(update('host', id, { winnerCount: 2 }));
  await assertFails(update('host', id, { campsiteIds: ['hostCamp'] }));
  await assertFails(update('host', id, { campsiteIds: ['hostCamp', 'coCamp', 'coCamp2'] }));
  await assertFails(update('host', id, { ownerIds: ['host', 'co', 'other'] }));
  await assertSucceeds(update('host', id, { invitedCampsiteIds: ['coCamp2'] }));
  await assertSucceeds(update('host', id, { campsiteIds: ['hostCamp'], ownerIds: ['host'] }));
  const joined = await seeded({ ...accepted, registrationStartAt: at(-day), entrantCount: 2 });
  await assertFails(update('host', joined, { invitedCampsiteIds: ['otherCamp'] }));
});

test('co-owners cannot change dates, end registration, or edit another owner\'s lottery', async () => {
  const id = await seeded({ ...accepted, registrationStartAt: at(-day) });
  await assertFails(update('co', id, { registrationEndAt: at(5 * day) }));
  await assertFails(update('co', id, { registrationEndAt: serverTimestamp() }));
  await assertSucceeds(update('host', id, { registrationEndAt: serverTimestamp() }));
});

/** A drawn shared lottery with one winner who has not answered yet. */
async function drawn() {
  const id = await seeded({ ...accepted, registrationStartAt: at(-3 * day), registrationEndAt: at(-2 * day),
    bookingStartAt: at(-day), bookingEndAt: at(5 * day), entrantCount: 1, winnersDrawn: true });
  const offerId = `${id}_entrant`;
  await seed(`waitlist/${offerId}`, { lotteryId: id, userId: 'entrant', status: 'won' });
  await seed(`offers/${offerId}`, { lotteryId: id, userId: 'entrant', campsiteIds: ['hostCamp', 'coCamp'],
    status: 'pending', response: null, expiresAt: (await getDoc(doc(db('host'), `lotteries/${id}`))).data().bookingEndAt });
  return { id, offerId, reservationId: `request-${++sequence}` };
}
function accept(f, ownerId, campsiteId = 'coCamp') {
  const client = db('entrant'), batch = writeBatch(client);
  batch.set(doc(client, `reservations/${f.reservationId}`), { lotteryId: f.id, offerId: f.offerId, campsiteId,
    userId: 'entrant', ownerId, startDate: Timestamp.fromMillis(tomorrow), endDate: Timestamp.fromMillis(tomorrow + 2 * day),
    guestCount: 2, totalPrice: 3000, rulesAccepted: true, status: 'requested', cancellationRequested: false,
    createdAt: serverTimestamp(), updatedAt: serverTimestamp() });
  batch.update(doc(client, `offers/${f.offerId}`), { response: 'accept', reservationId: f.reservationId,
    respondedAt: serverTimestamp(), updatedAt: serverTimestamp() });
  return batch.commit();
}
function confirm(f, uid) {
  const client = db(uid);
  return runTransaction(client, async tx => {
    const reservation = doc(client, `reservations/${f.reservationId}`);
    await tx.get(reservation);
    await tx.get(doc(client, `offers/${f.offerId}`));
    for (const date of nights) await tx.get(doc(client, `bookedNights/coCamp_${date}`));
    for (const date of nights) tx.set(doc(client, `bookedNights/coCamp_${date}`), { campsiteId: 'coCamp', reservationId: f.reservationId, date });
    tx.update(reservation, { status: 'confirmed', updatedAt: serverTimestamp() });
    tx.update(doc(client, `offers/${f.offerId}`), { status: 'used', updatedAt: serverTimestamp() });
    tx.set(doc(client, `notifications/reservation_confirmed_${f.reservationId}`), { toUserId: 'entrant', fromUserId: null,
      lotteryId: f.id, reservationId: f.reservationId, type: 'reservation_confirmed', title: 'Reservation confirmed',
      body: 'Your campsite reservation is confirmed. View your booking details.', read: false,
      createdAt: serverTimestamp(), updatedAt: serverTimestamp() });
  });
}

test('a booking for a co-owner\'s campsite belongs to and is confirmed by that co-owner', async () => {
  const f = await drawn();
  await assertSucceeds(getDoc(doc(db('co'), `offers/${f.offerId}`)));
  await assertSucceeds(getDoc(doc(db('co'), `waitlist/${f.offerId}`)));
  await assertSucceeds(getDoc(doc(db('co'), `lotteries/${f.id}/bookingEligibility/entrant`)));
  await assertFails(getDoc(doc(db('other'), `offers/${f.offerId}`)));
  await assertFails(accept(f, 'host'));
  await assertFails(accept(f, 'other'));
  await assertSucceeds(accept(f, 'co'));
  await assertFails(confirm(f, 'host'));
  await assertSucceeds(confirm(f, 'co'));
  assert.equal((await getDoc(doc(db('entrant'), `reservations/${f.reservationId}`))).data().status, 'confirmed');
  assert.equal((await getDoc(doc(db('entrant'), `offers/${f.offerId}`))).data().status, 'used');
});

test('co-owners can notify the lottery\'s entrants and be messaged about it; outsiders cannot', async () => {
  const f = await drawn();
  const notice = uid => setDoc(doc(db(uid), `ownerNotices/notice-${++sequence}`), { ownerId: uid, lotteryId: f.id,
    message: 'Fire ban this weekend.', recipientIds: ['entrant'], createdAt: serverTimestamp(), updatedAt: serverTimestamp() });
  await assertSucceeds(notice('co'));
  await assertFails(notice('other'));
  const chat = (ownerId, campsiteId) => setDoc(doc(db('entrant'), `conversations/chat-${++sequence}`), { campsiteId,
    lotteryId: f.id, reservationId: null, entrantId: 'entrant', ownerId, lastMessage: '',
    createdAt: serverTimestamp(), updatedAt: serverTimestamp() });
  await assertSucceeds(chat('co', 'coCamp'));
  await assertFails(chat('other', 'otherCamp'));
});
