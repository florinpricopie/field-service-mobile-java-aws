import assert from 'node:assert/strict';
import { createHmac } from 'node:crypto';
import { readFileSync } from 'node:fs';
import test, { after, before } from 'node:test';
import { MongoClient, ObjectId } from 'mongodb';

const api = process.env.TEST_API_URL ?? 'http://127.0.0.1:3000';
const mongo = new MongoClient(process.env.TEST_MONGO_URI ?? 'mongodb://127.0.0.1:27018/field_service_mobile');
const orders = mongo.db().collection('workOrders');
const incomingId = new ObjectId();
const completedId = new ObjectId();
const missingId = new ObjectId();
let jamie, casey, alex, mara;

async function request(path, { method = 'GET', token, json } = {}) {
  const headers = {};
  if (token) headers.Authorization = `Bearer ${token}`;
  if (json) headers['Content-Type'] = 'application/json';
  const response = await fetch(new URL(`/api/v1${path}`, api), {
    method,
    headers,
    body: json ? JSON.stringify(json) : undefined,
  });
  return { status: response.status, headers: response.headers, body: await response.json() };
}

async function login(name) {
  const { status, body } = await request('/auth/login', {
    method: 'POST',
    json: { email: `${name}@field-service.test`, password: `${name}-field-demo` },
  });
  assert.equal(status, 200);
  return { token: body.accessToken, ...body.user };
}

before(async () => {
  [jamie, casey, alex, mara] = await Promise.all(['jamie', 'casey', 'alex', 'mara'].map(login));
  const fields = {
    address: '1 Test Street',
    description: 'Exercise the work order contract through SAM.',
    scheduledStartAt: new Date('2026-01-01T10:00:00.000Z'),
    scheduledEndAt: new Date('2026-01-01T11:00:00.000Z'),
  };
  const completedAt = new Date('2026-01-01T10:45:00.000Z');
  await orders.insertMany([
    {
      ...fields, _id: incomingId, title: 'Workflow test request', status: 'available',
      companyId: null, technicianId: null, receivedAt: new Date(), startedAt: null, report: null, history: [],
    },
    {
      ...fields, _id: completedId, title: 'Earlier completed order', status: 'completed',
      companyId: new ObjectId(alex.companyId), technicianId: new ObjectId(alex.id),
      startedAt: fields.scheduledStartAt,
      report: { note: 'Already fixed', completedAt, photoKey: 'earlier.jpg' },
      history: [{ status: 'assigned', at: fields.scheduledStartAt, actorId: null }],
    },
  ]);
});

after(async () => {
  try {
    await orders.deleteMany({ _id: { $in: [incomingId, completedId] } });
  } finally {
    await mongo.close();
  }
});

test('protected routes enforce bearer expiry, account scope, role, and valid IDs', async () => {
  const unauthenticated = await request('/dispatch/inbox');
  assert.equal(unauthenticated.status, 401);
  assert.equal(unauthenticated.headers.get('www-authenticate'), 'Bearer');
  assert.equal((await request('/dispatch/inbox', { token: 'invalid' })).status, 401);
  const claimPath = `/dispatch/${incomingId}/claim`;
  const unauthenticatedClaim = await request(claimPath, { method: 'POST' });
  assert.equal(unauthenticatedClaim.status, 401);
  assert.equal(unauthenticatedClaim.headers.get('www-authenticate'), 'Bearer');
  assert.equal((await request(claimPath, { ...alex, method: 'POST' })).status, 403);
  const unknownRoute = await request(claimPath);
  assert.equal(unknownRoute.status, 404);
  assert.deepEqual(unknownRoute.body, { message: 'Not found' });

  const config = process.env.TEST_SAM_ENV_FILE ?? 'sam-env.json';
  const { Parameters: { JWT_SECRET } } = JSON.parse(readFileSync(config, 'utf8'));
  const header = Buffer.from(JSON.stringify({ alg: 'HS256', typ: 'JWT' })).toString('base64url');
  const now = Math.floor(Date.now() / 1000);
  for (const claims of [{ sub: jamie.id, exp: now - 60 }, { sub: String(missingId), exp: now + 60 }]) {
    const payload = Buffer.from(JSON.stringify(claims)).toString('base64url');
    const signature = createHmac('sha256', JWT_SECRET).update(`${header}.${payload}`).digest('base64url');
    assert.equal((await request('/dispatch/inbox', { token: `${header}.${payload}.${signature}` })).status, 401);
  }

  assert.equal((await request('/dispatch/inbox', alex)).status, 403);
  assert.equal((await request('/work-orders', jamie)).status, 403);
  assert.equal((await request('/dispatch/company/invalid', jamie)).status, 400);
  assert.equal((await request('/work-orders/invalid', alex)).status, 400);
  assert.equal((await request(`/dispatch/${missingId}/assign`, { method: 'POST', token: jamie.token, json: {} })).status, 400);
});

test('rosters and lists keep the response shape, scope and ordering of the original API', async () => {
  const roster = await request('/dispatch/technicians', jamie);
  assert.equal(roster.status, 200);
  assert.deepEqual(roster.body.technicians.map(({ displayName }) => displayName), ['Alex Demo', 'Sam Demo']);
  assert.deepEqual((await request('/dispatch/technicians', casey)).body.technicians,
    [{ id: mara.id, displayName: 'Mara Demo' }]);

  const company = await request('/dispatch/company', jamie);
  assert.equal(company.status, 200);
  assert.equal(company.body.companyName, 'Northline Service');
  assert.ok(company.body.workOrders.some(({ id }) => id === String(completedId)));
  assert.equal((await request('/dispatch/company', casey)).body.workOrders.some(({ id }) => id === String(completedId)), false);

  const technician = await request('/work-orders', alex);
  assert.equal(technician.status, 200);
  const schedule = technician.body.workOrders.map(({ scheduledStartAt, id }) => `${scheduledStartAt} ${id}`);
  assert.deepEqual(schedule, [...schedule].sort());
  assert.equal((await request(`/work-orders/${completedId}`, mara)).status, 404);

  const completed = await request(`/work-orders/${completedId}`, alex);
  assert.equal(completed.status, 200);
  assert.deepEqual(completed.body.report, {
    note: 'Already fixed', completedAt: '2026-01-01T10:45:00.000Z',
    photoPath: `/api/v1/work-orders/${completedId}/report/photo`,
  });
  assert.equal(completed.body.history[0].actorId, null);
  assert.deepEqual((await request(`/dispatch/company/${completedId}`, jamie)).body.technician,
    { id: alex.id, displayName: 'Alex Demo' });
});

test('concurrent claim, assignment and start each write a single state transition', async () => {
  const inbox = await request('/dispatch/inbox', jamie);
  assert.equal(inbox.status, 200);
  assert.ok(inbox.body.requests.some(({ id }) => id === String(incomingId)));
  const claimPath = `/dispatch/${incomingId}/claim`;
  const [northlineClaim, southbankClaim] = await Promise.all([jamie, casey].map(({ token }) =>
    request(claimPath, { method: 'POST', token })));
  assert.deepEqual([northlineClaim.status, southbankClaim.status].sort(), [200, 409]);
  const [winner, loser, technician, outsider, claim] = northlineClaim.status === 200
    ? [jamie, casey, alex, mara, northlineClaim]
    : [casey, jamie, mara, alex, southbankClaim];
  assert.equal(claim.body.status, 'claimed');
  assert.equal(claim.body.id, String(incomingId));
  assert.equal(claim.body.technician, null);
  assert.equal((await request(`/dispatch/company/${incomingId}`, loser)).status, 404);
  assert.equal((await request(`/dispatch/${missingId}/claim`, { method: 'POST', token: winner.token })).status, 404);

  const assignPath = `/dispatch/${incomingId}/assign`;
  const assign = technicianId => request(assignPath, {
    method: 'POST', token: winner.token, json: { technicianId },
  });
  assert.equal((await assign(outsider.id)).status, 404);
  const assignments = await Promise.all([assign(technician.id), assign(technician.id)]);
  assert.deepEqual(assignments.map(({ status }) => status).sort(), [200, 409]);
  assert.deepEqual(assignments.find(({ status }) => status === 200).body.technician,
    { id: technician.id, displayName: technician.displayName });

  assert.ok((await request('/work-orders', technician)).body.workOrders.some(({ id }) => id === String(incomingId)));
  assert.equal((await request(`/work-orders/${incomingId}`, outsider)).status, 404);
  const startPath = `/work-orders/${incomingId}/start`;
  assert.equal((await request(startPath, { method: 'POST', token: outsider.token })).status, 404);
  const starts = await Promise.all([0, 1].map(() => request(startPath, { method: 'POST', token: technician.token })));
  assert.deepEqual(starts.map(({ status }) => status).sort(), [200, 409]);
  const started = starts.find(({ status }) => status === 200).body;
  assert.equal(started.status, 'in_progress');
  assert.equal(started.report, null);
  assert.deepEqual(started.history.map(({ status, actorId }) => [status, actorId]),
    [['assigned', winner.id], ['in_progress', technician.id]]);
  assert.equal(started.startedAt, started.history[1].at);
  assert.equal((await request(`/dispatch/company/${incomingId}`, winner)).body.status, 'in_progress');
});
