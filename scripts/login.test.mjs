import assert from 'node:assert/strict';
import { createHmac } from 'node:crypto';
import { readFileSync } from 'node:fs';
import test from 'node:test';

const api = process.env.TEST_API_URL ?? 'http://127.0.0.1:3000';
const loginUrl = new URL('/api/v1/auth/login', api);
const companyId = '300000000000000000000001';

function sendLogin(body) {
  return fetch(loginUrl, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body,
  });
}

test('health reports that MongoDB is available', async () => {
  const response = await fetch(new URL('/health', api));
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { status: 'ok' });
});

for (const account of [
  { role: 'manager', email: ' \u00a0JAMIE@FIELD-SERVICE.TEST ', password: 'jamie-field-demo', id: '100000000000000000000003', displayName: 'Jamie Demo' },
  { role: 'technician', email: 'alex@field-service.test', password: 'alex-field-demo', id: '100000000000000000000001', displayName: 'Alex Demo' },
]) {
  test(`login returns the original ${account.role} session and a signed one-hour JWT`, async () => {
    const { email, password, id, displayName, role } = account;
    const response = await sendLogin(JSON.stringify({ email, password }));
    assert.equal(response.status, 200);
    const { accessToken, ...session } = await response.json();
    const expected = { expiresIn: 3_600, user: { id, displayName, role, companyId } };
    if (role === 'technician') expected.technician = { id, displayName };
    assert.deepEqual(session, expected);

    const [header, payload, signature] = accessToken.split('.');
    const config = process.env.TEST_SAM_ENV_FILE ?? 'sam-env.json';
    const jwtSecret = JSON.parse(readFileSync(config, 'utf8')).Parameters.JWT_SECRET;
    const expectedSignature = createHmac('sha256', jwtSecret).update(`${header}.${payload}`).digest('base64url');
    assert.equal(signature === expectedSignature, true, 'JWT signature must match the configured secret');
    assert.equal(JSON.parse(Buffer.from(header, 'base64url')).alg, 'HS256');
    const claims = JSON.parse(Buffer.from(payload, 'base64url'));
    assert.equal(claims.sub, id);
    assert.equal(claims.exp - claims.iat, 3_600);
  });
}

test('wrong passwords and unknown accounts return the same unauthorized response', async () => {
  for (const email of ['alex@field-service.test', 'missing@field-service.test']) {
    const response = await sendLogin(JSON.stringify({ email, password: 'wrong-password' }));
    assert.equal(response.status, 401);
    assert.deepEqual(await response.json(), { message: 'Invalid email or password' });
  }
});

test('malformed or incomplete login requests return bad request', async () => {
  for (const body of ['{', '{}', 'null', '{"email":"alex@field-service.test"}']) {
    const response = await sendLogin(body);
    assert.equal(response.status, 400);
  }
});

test('work-order detail and completion reject unauthenticated requests', async () => {
  const path = '/api/v1/work-orders/100000000000000000000001';
  for (const [suffix, method] of [['/complete', 'POST'], ['', 'GET']]) {
    const response = await fetch(new URL(path + suffix, api), { method });
    assert.equal(response.status, 401);
    assert.equal(response.headers.get('www-authenticate'), 'Bearer');
  }
});
