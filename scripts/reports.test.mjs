import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test, { after, before } from 'node:test';
import { setTimeout as delay } from 'node:timers/promises';
import { MongoClient, ObjectId } from 'mongodb';

const api = 'http://127.0.0.1:3001/api/v1';
const mockBucket = 'http://127.0.0.1:19090/field-service-test-reports';
const mongo = new MongoClient('mongodb://127.0.0.1:27018/field_service_reports_test');
const orders = mongo.db().collection('workOrders');
const orderId = new ObjectId();
const waitingOrderId = new ObjectId();
const largePhotoOrderId = new ObjectId();
const retryOrderId = new ObjectId();
const legacyReportOrderId = new ObjectId();
const jpeg = readFileSync(new URL('../apps/mobile/src/features/work-orders/assets/demo-repair.jpg', import.meta.url));
let alex, mara, jamie;

async function login(name) {
  const response = await fetch(`${api}/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: `${name}@field-service.test`, password: `${name}-field-demo` }),
  });
  assert.equal(response.status, 200);
  return response.json();
}

function authorization(account) {
  return { Authorization: `Bearer ${account.accessToken}` };
}

function form(note, photo = jpeg, type = 'image/jpeg') {
  const data = new FormData();
  data.append('note', note);
  data.append('photo', new Blob([photo], { type }), 'report.jpg');
  return data;
}

function complete(id, account, body) {
  return fetch(`${api}/work-orders/${id}/complete`, {
    method: 'POST', headers: authorization(account), body,
  });
}

function state(id, account) {
  return fetch(`${api}/work-orders/${id}`, {
    headers: account ? authorization(account) : undefined,
  });
}

function signedPhoto(url, key) {
  const signed = new URL(url);
  const bucket = new URL(mockBucket);
  assert.equal(signed.origin, bucket.origin);
  assert.ok(signed.pathname.startsWith(`${bucket.pathname}/`));
  if (key) assert.equal(signed.pathname, `${bucket.pathname}/${key}`);
  assert.equal(signed.searchParams.get('X-Amz-Expires'), '300');
  assert.match(signed.searchParams.get('X-Amz-Signature'), /^[0-9a-f]{64}$/);
  return signed;
}

async function assertPhotoBytes(url, photo) {
  const image = await fetch(url);
  assert.equal(image.status, 200);
  assert.equal(image.headers.get('content-type'), 'image/jpeg');
  assert.equal(image.headers.get('cache-control'), 'private, no-store');
  assert.deepEqual(Buffer.from(await image.arrayBuffer()), photo);
}

async function listPhotoKeys() {
  const response = await fetch(`${mockBucket}?list-type=2`);
  assert.equal(response.status, 200);
  return new Set(Array.from((await response.text()).matchAll(/<Key>([^<]+)<\/Key>/g), match => match[1]));
}

before(async () => {
  [alex, mara, jamie] = await Promise.all(['alex', 'mara', 'jamie'].map(login));
  const startedAt = new Date('2026-01-01T10:00:00.000Z');
  const completedAt = new Date('2026-01-01T10:30:00.000Z');
  const base = {
    title: 'Report integration test', address: '1 Test Street', description: 'Validate report and JPEG storage.',
    companyId: new ObjectId(alex.user.companyId), technicianId: new ObjectId(alex.user.id),
    scheduledStartAt: startedAt, scheduledEndAt: new Date('2026-01-01T11:00:00.000Z'),
    startedAt, report: null, history: [{ status: 'in_progress', at: startedAt, actorId: new ObjectId(alex.user.id) }],
  };
  await orders.insertMany([
    { ...base, _id: orderId, status: 'in_progress' },
    { ...base, _id: waitingOrderId, status: 'assigned', startedAt: null, history: [] },
    { ...base, _id: largePhotoOrderId, status: 'in_progress' },
    { ...base, _id: retryOrderId, status: 'in_progress' },
    {
      ...base, _id: legacyReportOrderId, status: 'completed',
      report: { note: 'Previously repaired', completedAt },
      history: [...base.history, { status: 'completed', at: completedAt, actorId: base.technicianId }],
    },
  ]);
});

after(async () => {
  const fixture = { _id: { $in: [orderId, waitingOrderId, largePhotoOrderId, retryOrderId, legacyReportOrderId] } };
  try {
    for (const order of await orders.find(fixture).project({ 'report.photoKey': 1 }).toArray()) {
      if (order.report?.photoKey) {
        const response = await fetch(`${mockBucket}/${order.report.photoKey}`, { method: 'DELETE' });
        assert.equal(response.status, 204);
      }
    }
  } finally {
    try {
      await orders.deleteMany(fixture);
    } finally {
      await mongo.close();
    }
  }
});

test('completion rejects invalid multipart, note and JPEG payloads', async () => {
  const duplicate = form('Completed');
  duplicate.append('note', 'Duplicate');
  const missing = new FormData();
  missing.append('note', 'Missing photo');
  const examples = [
    [415, 'not multipart'],
    [400, duplicate],
    [400, missing],
    [400, form(' \u00a0  ')],
    [400, form('x'.repeat(1_001))],
    [415, form('Completed', jpeg, 'image/png')],
    [415, form('Completed', jpeg.subarray(0, jpeg.length / 2))],
  ];
  for (const [status, payload] of examples) {
    assert.equal((await complete(orderId, alex, payload)).status, status);
  }
  assert.equal((await orders.findOne({ _id: orderId })).report, null);
});

test('only an assigned technician with an in-progress order can complete it', async () => {
  assert.equal((await complete(orderId, jamie, form('Completed'))).status, 403);
  assert.equal((await complete(orderId, mara, form('Completed'))).status, 404);
  assert.equal((await complete(waitingOrderId, alex, form('Completed'))).status, 409);
  const unpublished = await state(orderId, alex);
  assert.equal(unpublished.status, 200);
  assert.equal(unpublished.headers.get('cache-control'), 'private, no-store');
  assert.equal((await unpublished.json()).report, null);
});

test('a 4 MiB JPEG is accepted through SAM and saved intact', async () => {
  const padded = Buffer.concat([jpeg, Buffer.alloc(4 * 1024 * 1024 - jpeg.length)]);
  const response = await complete(largePhotoOrderId, alex, form('Checked the valve.', padded));
  assert.equal(response.status, 200);
  assert.equal(response.headers.get('cache-control'), 'private, no-store');
  const body = await response.json();
  assert.equal(body.status, 'completed');
  await assertPhotoBytes(signedPhoto(body.report.photoUrl), padded);
});

test('concurrent completion persists one report and projects an authorized five-minute JPEG link', async () => {
  const originalKeys = await listPhotoKeys();
  const attempts = await Promise.all([
    complete(orderId, alex, form('  Replaced the gasket.  ')),
    complete(orderId, alex, form('  Tested the seal.  ')),
  ]);
  assert.deepEqual(attempts.map(({ status }) => status).sort(), [200, 409]);
  const success = attempts.find(({ status }) => status === 200);
  assert.equal(success.headers.get('cache-control'), 'private, no-store');
  const body = await success.json();
  assert.equal(body.status, 'completed');
  assert.ok(['Replaced the gasket.', 'Tested the seal.'].includes(body.report.note));
  assert.deepEqual(body.history.at(-1), { status: 'completed', at: body.report.completedAt, actorId: alex.user.id });
  assert.equal(Object.hasOwn(body.report, 'photoPath'), false);
  assert.equal(Object.hasOwn(body.report, 'photoKey'), false);

  const saved = await orders.findOne({ _id: orderId });
  assert.equal(saved.report.note, body.report.note);
  assert.deepEqual([...(await listPhotoKeys())].filter(key => !originalKeys.has(key)), [saved.report.photoKey]);
  const anonymous = await state(orderId);
  assert.equal(anonymous.status, 401);
  assert.equal(anonymous.headers.get('www-authenticate'), 'Bearer');
  assert.equal((await state(orderId, mara)).status, 404);
  assert.equal((await state(orderId, jamie)).status, 403);

  const completionUrl = signedPhoto(body.report.photoUrl, saved.report.photoKey);
  await assertPhotoBytes(completionUrl, jpeg);

  // S3 signatures use timestamps with one-second precision.
  await delay(1_100);
  const detail = await state(orderId, alex);
  assert.equal(detail.status, 200);
  assert.equal(detail.headers.get('cache-control'), 'private, no-store');
  const { report } = await detail.json();
  assert.deepEqual(report, { ...body.report, photoUrl: report.photoUrl });
  const renewed = signedPhoto(report.photoUrl, saved.report.photoKey);
  assert.ok(renewed.searchParams.get('X-Amz-Date') > completionUrl.searchParams.get('X-Amz-Date'));
  await assertPhotoBytes(renewed, jpeg);
});

test('retrying a completed report returns a conflict and preserves its history and photo', async () => {
  const first = await complete(retryOrderId, alex, form('Original report'));
  assert.equal(first.status, 200);
  const completed = await first.json();
  assert.equal(completed.status, 'completed');
  assert.equal(completed.report.note, 'Original report');
  const saved = await orders.findOne({ _id: retryOrderId });

  const replacementPhoto = Buffer.concat([jpeg, Buffer.alloc(1)]);
  const retry = await complete(retryOrderId, alex, form('Replacement report', replacementPhoto));
  assert.equal(retry.status, 409);
  assert.deepEqual(await retry.json(), { message: 'Work order cannot be completed' });
  assert.deepEqual(await orders.findOne({ _id: retryOrderId }), saved);

  const detail = await state(retryOrderId, alex);
  assert.equal(detail.status, 200);
  const reread = await detail.json();
  assert.deepEqual(reread, { ...completed, report: { ...completed.report, photoUrl: reread.report.photoUrl } });
  await assertPhotoBytes(signedPhoto(reread.report.photoUrl, saved.report.photoKey), jpeg);
});

test('a legacy report returns a null URL and the former photo route falls through', async () => {
  const detail = await state(legacyReportOrderId, alex);
  assert.equal(detail.status, 200);
  assert.equal(detail.headers.get('cache-control'), 'private, no-store');
  const { status, report } = await detail.json();
  assert.equal(status, 'completed');
  assert.deepEqual(report, {
    note: 'Previously repaired', completedAt: '2026-01-01T10:30:00.000Z',
    photoUrl: null,
  });

  for (const headers of [{}, authorization(alex)]) {
    const formerRoute = await fetch(`${api}/work-orders/${orderId}/report/photo`, { headers, redirect: 'manual' });
    assert.equal(formerRoute.status, 404);
    assert.equal(formerRoute.headers.get('location'), null);
    assert.deepEqual(await formerRoute.json(), { message: 'Not found' });
  }
});
