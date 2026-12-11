import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test, { after, before } from 'node:test';
import { MongoClient, ObjectId } from 'mongodb';

const api = 'http://127.0.0.1:3001/api/v1';
const mockBucket = 'http://127.0.0.1:19090/field-service-test-reports';
const mongo = new MongoClient('mongodb://127.0.0.1:27018/field_service_reports_test');
const orders = mongo.db().collection('workOrders');
const orderId = new ObjectId();
const waitingOrderId = new ObjectId();
const largePhotoOrderId = new ObjectId();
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

function openPhoto(id, account) {
  return fetch(`${api}/work-orders/${id}/report/photo`, {
    headers: account ? authorization(account) : undefined, redirect: 'manual',
  });
}

async function listPhotoKeys() {
  const response = await fetch(`${mockBucket}?list-type=2`);
  assert.equal(response.status, 200);
  return new Set(Array.from((await response.text()).matchAll(/<Key>([^<]+)<\/Key>/g), match => match[1]));
}

before(async () => {
  [alex, mara, jamie] = await Promise.all(['alex', 'mara', 'jamie'].map(login));
  const startedAt = new Date('2026-01-01T10:00:00.000Z');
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
  ]);
});

after(async () => {
  const fixture = { _id: { $in: [orderId, waitingOrderId, largePhotoOrderId] } };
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
  const unpublished = await openPhoto(orderId, alex);
  assert.equal(unpublished.status, 404);
  assert.equal(unpublished.headers.get('cache-control'), 'private, no-store');
});

test('a 4 MiB JPEG is accepted through SAM and saved intact', async () => {
  const padded = Buffer.concat([jpeg, Buffer.alloc(4 * 1024 * 1024 - jpeg.length)]);
  const response = await complete(largePhotoOrderId, alex, form('Checked the valve.', padded));
  assert.equal(response.status, 200);
  assert.equal((await response.json()).status, 'completed');
  const redirect = await openPhoto(largePhotoOrderId, alex);
  assert.equal(redirect.status, 302);
  const image = await fetch(redirect.headers.get('location'));
  assert.equal(image.status, 200);
  assert.deepEqual(Buffer.from(await image.arrayBuffer()), padded);
});

test('concurrent completion persists one report and projects an authorized five-minute JPEG link', async () => {
  const originalKeys = await listPhotoKeys();
  const attempts = await Promise.all([
    complete(orderId, alex, form('  Replaced the gasket.  ')),
    complete(orderId, alex, form('  Tested the seal.  ')),
  ]);
  assert.deepEqual(attempts.map(({ status }) => status).sort(), [200, 409]);
  const body = await attempts.find(({ status }) => status === 200).json();
  assert.equal(body.status, 'completed');
  assert.ok(['Replaced the gasket.', 'Tested the seal.'].includes(body.report.note));
  assert.deepEqual(body.history.at(-1), { status: 'completed', at: body.report.completedAt, actorId: alex.user.id });
  assert.equal(body.report.photoPath, `/api/v1/work-orders/${orderId}/report/photo`);
  assert.equal(Object.hasOwn(body.report, 'photoKey'), false);

  const saved = await orders.findOne({ _id: orderId });
  assert.equal(saved.report.note, body.report.note);
  assert.deepEqual([...(await listPhotoKeys())].filter(key => !originalKeys.has(key)), [saved.report.photoKey]);
  assert.equal((await openPhoto(orderId)).status, 401);
  assert.equal((await openPhoto(orderId, mara)).status, 404);
  assert.equal((await openPhoto(orderId, jamie)).status, 403);

  const redirect = await openPhoto(orderId, alex);
  assert.equal(redirect.status, 302);
  assert.equal(redirect.headers.get('cache-control'), 'private, no-store');
  const signedUrl = new URL(redirect.headers.get('location'));
  assert.equal(signedUrl.origin, 'http://127.0.0.1:19090');
  assert.equal(signedUrl.searchParams.get('X-Amz-Expires'), '300');
  assert.ok(signedUrl.searchParams.has('X-Amz-Signature'));
  const image = await fetch(signedUrl);
  assert.equal(image.status, 200);
  assert.equal(image.headers.get('content-type'), 'image/jpeg');
  assert.equal(image.headers.get('cache-control'), 'private, no-store');
  assert.deepEqual(Buffer.from(await image.arrayBuffer()), jpeg);

  const detail = await fetch(`${api}/work-orders/${orderId}`, { headers: authorization(alex) });
  assert.equal(detail.status, 200);
  assert.deepEqual((await detail.json()).report, body.report);
});
