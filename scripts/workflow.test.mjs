import assert from 'node:assert/strict';
import { createHmac } from 'node:crypto';
import { readFileSync } from 'node:fs';
import test, { after, before } from 'node:test';
import { MongoClient, ObjectId } from 'mongodb';

const api = process.env.TEST_API_URL ?? 'http://127.0.0.1:3000';
const mongo = new MongoClient(process.env.TEST_MONGO_URI ?? 'mongodb://127.0.0.1:27018/field_service_mobile');
const orders = mongo.db().collection('workOrders');
const users = mongo.db().collection('users');
const incomingId = new ObjectId();
const completedId = new ObjectId();
const missingId = new ObjectId();
const laterRequestId = new ObjectId();
const earlierRequestId = new ObjectId();
const assignedOrderId = new ObjectId();
const fields = {
  address: '1 Test Street',
  description: 'Exercise the work order contract through SAM.',
  scheduledStartAt: new Date('2026-01-01T10:00:00.000Z'),
  scheduledEndAt: new Date('2026-01-01T11:00:00.000Z'),
};
const incomingRequests = [
  { _id: earlierRequestId, title: 'Earlier baseline request', receivedAt: new Date('2026-01-01T08:00:00.000Z') },
  { _id: laterRequestId, title: 'Later baseline request', receivedAt: new Date('2026-01-01T09:00:00.000Z') },
];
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

function signedToken(claims) {
  const config = process.env.TEST_SAM_ENV_FILE ?? 'sam-env.json';
  const { Parameters: { JWT_SECRET } } = JSON.parse(readFileSync(config, 'utf8'));
  const header = Buffer.from(JSON.stringify({ alg: 'HS256', typ: 'JWT' })).toString('base64url');
  const payload = Buffer.from(JSON.stringify(claims)).toString('base64url');
  const signature = createHmac('sha256', JWT_SECRET).update(`${header}.${payload}`).digest('base64url');
  return `${header}.${payload}.${signature}`;
}

before(async () => {
  [jamie, casey, alex, mara] = await Promise.all(['jamie', 'casey', 'alex', 'mara'].map(login));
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
    ...[...incomingRequests].reverse().map(incoming => ({
      ...fields, ...incoming, status: 'available', companyId: null, technicianId: null,
      startedAt: null, report: null, history: [],
    })),
    {
      ...fields, _id: assignedOrderId, title: 'Same-company access test', status: 'assigned',
      companyId: new ObjectId(alex.companyId), technicianId: new ObjectId(alex.id),
      startedAt: null, report: null,
      history: [{ status: 'assigned', at: fields.scheduledStartAt, actorId: null }],
    },
  ]);
});

after(async () => {
  try {
    await orders.deleteMany({ _id: { $in: [incomingId, completedId, earlierRequestId, laterRequestId, assignedOrderId] } });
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

  const now = Math.floor(Date.now() / 1000);
  for (const claims of [{ sub: jamie.id, exp: now - 60 }, { sub: String(missingId), exp: now + 60 }]) {
    assert.equal((await request('/dispatch/inbox', { token: signedToken(claims) })).status, 401);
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
  assert.ok(company.body.workOrders.every(order => !Object.hasOwn(order, 'report')));
  assert.equal((await request('/dispatch/company', casey)).body.workOrders.some(({ id }) => id === String(completedId)), false);

  const technician = await request('/work-orders', alex);
  assert.equal(technician.status, 200);
  const schedule = technician.body.workOrders.map(({ scheduledStartAt, id }) => `${scheduledStartAt} ${id}`);
  assert.deepEqual(schedule, [...schedule].sort());
  assert.ok(technician.body.workOrders.every(order => !Object.hasOwn(order, 'report')));
  assert.ok(technician.body.workOrders.every(({ id }) => id !== String(incomingId)));
  assert.equal((await request(`/work-orders/${completedId}`, mara)).status, 404);

  const completed = await request(`/work-orders/${completedId}`, alex);
  assert.equal(completed.status, 200);
  assert.equal(completed.headers.get('cache-control'), 'private, no-store');
  assert.deepEqual(completed.body.report, {
    note: 'Already fixed', completedAt: '2026-01-01T10:45:00.000Z', photoUrl: completed.body.report.photoUrl,
  });
  const signed = new URL(completed.body.report.photoUrl);
  assert.equal(signed.pathname, '/field-service-test-reports/earlier.jpg');
  assert.equal(signed.searchParams.get('X-Amz-Expires'), '300');
  assert.equal(completed.body.history[0].actorId, null);
  const managerDetail = await request(`/dispatch/company/${completedId}`, jamie);
  assert.deepEqual(managerDetail.body.technician, { id: alex.id, displayName: 'Alex Demo' });
  assert.equal(Object.hasOwn(managerDetail.body, 'report'), false);
  assert.equal(Object.hasOwn(managerDetail.body, 'eligibleTechnicians'), false);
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
  assert.equal(Object.hasOwn(claim.body, 'eligibleTechnicians'), false);
  assert.equal((await request(`/dispatch/company/${incomingId}`, loser)).status, 404);
  const competingClaim = northlineClaim.status === 409 ? northlineClaim : southbankClaim;
  assert.deepEqual(competingClaim.body, { message: 'Request is no longer available' });
  assert.equal((await request(`/dispatch/${missingId}/claim`, { method: 'POST', token: winner.token })).status, 404);

  const claimedDetail = await request(`/dispatch/company/${incomingId}`, winner);
  assert.equal(claimedDetail.status, 200);
  assert.equal(claimedDetail.body.status, 'claimed');
  const eligible = claimedDetail.body.eligibleTechnicians;
  assert.deepEqual(eligible.map(({ displayName }) => displayName),
    northlineClaim.status === 200 ? ['Alex Demo', 'Sam Demo'] : ['Mara Demo']);
  assert.ok(eligible.some(({ id }) => id === technician.id));
  assert.ok(eligible.every(({ id }) => id !== outsider.id && id !== winner.id));

  const assignPath = `/dispatch/${incomingId}/assign`;
  const assign = technicianId => request(assignPath, {
    method: 'POST', token: winner.token, json: { technicianId },
  });
  for (const ineligibleId of [outsider.id, winner.id]) {
    const ineligible = await assign(ineligibleId);
    assert.equal(ineligible.status, 404);
    assert.deepEqual(ineligible.body, { message: 'Technician not found' });
  }
  const outsideCompany = await request(assignPath, {
    method: 'POST', token: loser.token, json: { technicianId: outsider.id },
  });
  assert.equal(outsideCompany.status, 404);
  assert.deepEqual(outsideCompany.body, { message: 'Work order not found' });

  const assignments = await Promise.all([assign(technician.id), assign(technician.id)]);
  assert.deepEqual(assignments.map(({ status }) => status).sort(), [200, 409]);
  assert.deepEqual(assignments.find(({ status }) => status === 200).body.technician,
    { id: technician.id, displayName: technician.displayName });
  assert.equal(Object.hasOwn(assignments.find(({ status }) => status === 200).body, 'eligibleTechnicians'), false);
  assert.deepEqual(assignments.find(({ status }) => status === 409).body, { message: 'Work order cannot be assigned' });

  assert.ok((await request('/work-orders', technician)).body.workOrders.some(({ id }) => id === String(incomingId)));
  assert.equal((await request(`/work-orders/${incomingId}`, outsider)).status, 404);
  const startPath = `/work-orders/${incomingId}/start`;
  assert.equal((await request(startPath, { method: 'POST', token: outsider.token })).status, 404);
  const starts = await Promise.all([0, 1].map(() => request(startPath, { method: 'POST', token: technician.token })));
  assert.deepEqual(starts.map(({ status }) => status).sort(), [200, 409]);
  assert.deepEqual(starts.find(({ status }) => status === 409).body, { message: 'Work order cannot be started' });
  const started = starts.find(({ status }) => status === 200).body;
  assert.equal(started.status, 'in_progress');
  assert.equal(started.report, null);
  assert.deepEqual(started.history.map(({ status, actorId }) => [status, actorId]),
    [['assigned', winner.id], ['in_progress', technician.id]]);
  assert.equal(started.startedAt, started.history[1].at);
  const saved = await orders.findOne({ _id: incomingId });
  assert.equal(saved.startedAt.toISOString(), started.startedAt);
  assert.deepEqual(saved.history.filter(({ status }) => status === 'in_progress'), [
    { status: 'in_progress', at: saved.startedAt, actorId: new ObjectId(technician.id) },
  ]);
  assert.equal((await request(`/dispatch/company/${incomingId}`, winner)).body.status, 'in_progress');
});

test('start distinguishes a malformed ID, a missing order and a visible completed order', async () => {
  const completedBefore = await orders.findOne({ _id: completedId });
  for (const [id, status, message] of [
    ['invalid', 400, 'Invalid id'],
    [missingId, 404, 'Work order not found'],
    [completedId, 409, 'Work order cannot be started'],
  ]) {
    const response = await request(`/work-orders/${id}/start`, { method: 'POST', token: alex.token });
    assert.equal(response.status, status);
    assert.deepEqual(response.body, { message });
  }
  assert.deepEqual(await orders.findOne({ _id: completedId }), completedBefore);
});

test('a manager account without company membership cannot read or change dispatch work', async () => {
  const id = new ObjectId();
  await users.insertOne({
    _id: id, email: `baseline-${id}@field-service.test`, displayName: 'Unaffiliated Manager',
    role: 'manager', companyId: null,
  });
  try {
    const token = signedToken({ sub: String(id), exp: Math.floor(Date.now() / 1000) + 3_600 });
    const inbox = await request('/dispatch/inbox', { token });
    const claim = await request(`/dispatch/${missingId}/claim`, { method: 'POST', token });
    for (const response of [inbox, claim]) {
      assert.equal(response.status, 403);
      assert.deepEqual(response.body, { message: 'This account cannot access this resource' });
    }
  } finally {
    await users.deleteOne({ _id: id });
  }
});

test('the shared inbox projects requests in arrival order and removes a claimed request', async () => {
  const scheduledStartAt = fields.scheduledStartAt.toISOString();
  const scheduledEndAt = fields.scheduledEndAt.toISOString();
  const expected = incomingRequests.map(({ _id, title, receivedAt }) => ({
    id: String(_id), title, receivedAt: receivedAt.toISOString(), scheduledStartAt, scheduledEndAt,
  }));
  const fixtureIds = new Set(expected.map(({ id }) => id));
  const visibleRequests = async manager => {
    const inbox = await request('/dispatch/inbox', manager);
    assert.equal(inbox.status, 200);
    return inbox.body.requests.filter(({ id }) => fixtureIds.has(id));
  };
  assert.deepEqual(await visibleRequests(jamie), expected);
  assert.deepEqual(await visibleRequests(casey), expected);

  const claim = await request(`/dispatch/${earlierRequestId}/claim`, { method: 'POST', token: jamie.token });
  assert.equal(claim.status, 200);
  const saved = await orders.findOne({ _id: earlierRequestId });
  assert.deepEqual(claim.body, {
    id: String(earlierRequestId), title: expected[0].title, status: 'claimed', scheduledStartAt, scheduledEndAt,
    address: fields.address, description: fields.description, claimedAt: saved.claimedAt.toISOString(), technician: null,
  });
  assert.equal(String(saved.companyId), jamie.companyId);
  assert.equal(String(saved.claimedBy), jamie.id);
  assert.deepEqual(saved.history, []);
  assert.deepEqual(await visibleRequests(jamie), [expected[1]]);
  assert.deepEqual(await visibleRequests(casey), [expected[1]]);
});

test('technician list, detail and start are scoped to the assignee within a company', async () => {
  const sam = await login('sam');
  assert.equal(sam.companyId, alex.companyId);
  const id = String(assignedOrderId);
  const path = `/work-orders/${id}`;
  const summary = {
    id, title: 'Same-company access test', status: 'assigned',
    scheduledStartAt: fields.scheduledStartAt.toISOString(), scheduledEndAt: fields.scheduledEndAt.toISOString(),
  };
  const alexList = await request('/work-orders', alex);
  const samList = await request('/work-orders', sam);
  assert.equal(alexList.status, 200);
  assert.equal(samList.status, 200);
  assert.deepEqual(alexList.body.workOrders.find(order => order.id === id), summary);
  assert.equal(samList.body.workOrders.some(order => order.id === id), false);

  const deniedDetail = await request(path, sam);
  const deniedStart = await request(`${path}/start`, { method: 'POST', token: sam.token });
  for (const response of [deniedDetail, deniedStart]) {
    assert.equal(response.status, 404);
    assert.deepEqual(response.body, { message: 'Work order not found' });
  }

  const detail = await request(path, alex);
  assert.equal(detail.status, 200);
  assert.deepEqual(detail.body, {
    ...summary, address: fields.address, description: fields.description, startedAt: null, report: null,
    history: [{ status: 'assigned', at: summary.scheduledStartAt, actorId: null }],
  });
});
