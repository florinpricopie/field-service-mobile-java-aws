import { expect, jest, test } from '@jest/globals';
import { File } from 'expo-file-system';
import { loginWithPassword } from '../src/features/auth/api/login';
import { loginResponseSchema, storedSessionSchema } from '../src/features/auth/model/session';
import { getCompanyWork, listAvailableRequests, listCompanyWork } from '../src/features/dispatch/api/dispatch';
import { completeWorkOrder, getWorkOrder, listAssignedWorkOrders } from '../src/features/work-orders/api/work-orders';
import { formatDateTime, formatSchedule } from '../src/features/work-orders/model/work-orders';
import {
  assignedOrder, claimedOrder, completedOrder, inboxRequest, inProgressOrder,
  json, mockFetch, orderId, otherOrderId, photoUrl, technician, technicianUser, token, visitStart,
} from './fixtures';

const nativeGlobals = globalThis as typeof globalThis & { __DEV__: boolean };

function requestOptions() {
  return { accessToken: token, signal: new AbortController().signal };
}

test('normalizes technician-only login and stored sessions', () => {
  const login = { accessToken: token, expiresIn: 3_600, user: null, technician };
  expect(loginResponseSchema.parse(login)).toEqual({ accessToken: token, expiresIn: 3_600, user: technicianUser });
  expect(storedSessionSchema.parse({ accessToken: token, expiresAt: 123_456, technician }))
    .toEqual({ accessToken: token, expiresAt: 123_456, user: technicianUser });
});

test('a malformed modern account does not fall back to the legacy technician', () => {
  const body = {
    accessToken: token, expiresIn: 3_600, technician,
    user: { ...technician, role: 'manager', companyId: null },
  };
  expect(loginResponseSchema.safeParse(body).success).toBe(false);
  expect(storedSessionSchema.safeParse({ ...body, expiresAt: 123_456 }).success).toBe(false);
});

test.each([
  { route: 'login', payload: { accessToken: { token }, expiresIn: 3_600, technician },
    request: () => loginWithPassword('tech@example.test', 'password') },
  { route: 'inbox', payload: { requests: [{ ...inboxRequest, receivedAt: 'tomorrow' }] },
    request: () => listAvailableRequests(requestOptions()) },
  { route: 'company', payload: { companyName: null, workOrders: [{ ...claimedOrder, scheduledEndAt: 123 }] },
    request: () => listCompanyWork(requestOptions()) },
  { route: 'claimed order with invalid technicians', payload: { ...claimedOrder, eligibleTechnicians: [{ ...technician, displayName: null }] },
    request: () => getCompanyWork(orderId, requestOptions()) },
  { route: 'claimed order without a roster', payload: claimedOrder,
    request: () => getCompanyWork(orderId, requestOptions()) },
  { route: 'assigned work', payload: { workOrders: [{ ...assignedOrder, status: 'claimed' }] },
    request: () => listAssignedWorkOrders(requestOptions()) },
  { route: 'assigned work ID', payload: { workOrders: [{ ...assignedOrder, id: 'bad-id' }] },
    request: () => listAssignedWorkOrders(requestOptions()) },
])('rejects invalid $route JSON at the API boundary', async ({ payload, request }) => {
  mockFetch().mockResolvedValueOnce(json(payload));
  await expect(request()).rejects.toThrow('The server returned an invalid response.');
});

test('replaces JSON parse failures and ignores server error messages', async () => {
  mockFetch()
    .mockResolvedValueOnce(new Response('invalid JSON with private server details'))
    .mockResolvedValueOnce(json({ message: 'private server details' }, 403));

  await expect(getWorkOrder(orderId, requestOptions()))
    .rejects.toThrow(/^(The server returned an invalid response\.|Could not connect to the server\.)/);
  await expect(getWorkOrder(orderId, requestOptions())).rejects.toMatchObject({ status: 403, message: 'API request failed (403)' });
});

test('preserves nullable schedules and legacy history in reads', async () => {
  mockFetch()
    .mockResolvedValueOnce(json(inProgressOrder))
    .mockResolvedValueOnce(json({ companyName: null, workOrders: [{ ...claimedOrder, status: 'legacy_status' }] }));

  await expect(getWorkOrder(orderId, requestOptions())).resolves.toEqual(inProgressOrder);
  const company = await listCompanyWork(requestOptions());
  expect(company.workOrders[0]).toMatchObject({ status: 'legacy_status', scheduledEndAt: null });
  expect(formatSchedule(null, null)).toBe('Schedule unavailable');
  expect(formatSchedule(visitStart, null)).toBe(formatDateTime(visitStart));
});

test.each([
  { problem: 'a different order ID even with a valid signed URL', body: { ...completedOrder, id: otherOrderId } },
  { problem: 'an invalid order ID', body: { ...completedOrder, id: 'invalid' } },
  { problem: 'a report on an in-progress order', body: { ...completedOrder, status: 'in_progress' } },
  { problem: 'a relative photo URL', body: { ...completedOrder, report: { ...completedOrder.report, photoUrl: '/photo.jpg' } } },
  { problem: 'a protocol-relative photo URL', body: { ...completedOrder, report: { ...completedOrder.report, photoUrl: '//storage.example/photo.jpg' } } },
  { problem: 'a file photo URL', body: { ...completedOrder, report: { ...completedOrder.report, photoUrl: 'file:///cache/photo.jpg' } } },
  { problem: 'a malformed absolute URL', body: { ...completedOrder, report: { ...completedOrder.report, photoUrl: 'https:///photo.jpg' } } },
  { problem: 'a URL with credentials', body: { ...completedOrder, report: { ...completedOrder.report, photoUrl: 'https://user:secret@storage.example/photo.jpg' } } },
  { problem: 'a URL with empty user info', body: { ...completedOrder, report: { ...completedOrder.report, photoUrl: 'https://@storage.example/photo.jpg' } } },
  { problem: 'HTTP on an external host', body: { ...completedOrder, report: { ...completedOrder.report, photoUrl: 'http://storage.example/photo.jpg' } } },
  { problem: 'HTTP on a host resembling the emulator', body: {
    ...completedOrder, report: { ...completedOrder.report, photoUrl: 'http://10.0.2.2.storage.example/photo.jpg' },
  } },
  { problem: 'an absent photo URL', body: { ...completedOrder, report: { note: 'Checked', completedAt: visitStart } } },
  { problem: 'a missing completed report', body: { ...completedOrder, report: null } },
])('rejects $problem on detail and completion', async ({ body }) => {
  mockFetch().mockResolvedValueOnce(json(body)).mockResolvedValueOnce(json(body));
  const photo = new File('file:///cache/contract.jpg');

  await expect(getWorkOrder(orderId, requestOptions())).rejects.toThrow('The server returned an invalid response.');
  await expect(completeWorkOrder(orderId, 'Test note', photo, requestOptions()))
    .rejects.toThrow('The server returned an invalid response.');
});

test.each([photoUrl, null])('accepts a saved report for the requested ID with photo URL %s', async (url) => {
  const body = { ...completedOrder, report: { ...completedOrder.report, photoUrl: url } };
  mockFetch().mockResolvedValueOnce(json(body)).mockResolvedValueOnce(json(body));
  await expect(getWorkOrder(orderId, requestOptions())).resolves.toEqual(body);
  await expect(completeWorkOrder(orderId, 'Test note', new File('file:///cache/completed.jpg'), requestOptions())).resolves.toEqual(body);
});

test.each(['localhost', '127.0.0.1', '[::1]', '10.0.2.2'])('accepts HTTP photo downloads from %s in development', async (host) => {
  jest.replaceProperty(nativeGlobals, '__DEV__', true);
  const report = { ...completedOrder.report, photoUrl: `http://${host}:19090/bucket/photo.jpg?signature=test` };
  mockFetch().mockResolvedValueOnce(json({ ...completedOrder, report }));
  await expect(getWorkOrder(orderId, requestOptions())).resolves.toMatchObject({ report });
});

test('requires HTTPS photo URLs in release builds even on the emulator host', async () => {
  jest.replaceProperty(nativeGlobals, '__DEV__', false);
  const report = { ...completedOrder.report, photoUrl: 'http://10.0.2.2:19090/bucket/photo.jpg' };
  mockFetch().mockResolvedValueOnce(json({ ...completedOrder, report }));
  await expect(getWorkOrder(orderId, requestOptions())).rejects.toThrow('The server returned an invalid response.');
});
