import { afterEach, jest } from '@jest/globals';
import * as SecureStore from 'expo-secure-store';

export const api = 'https://field-service.test/api/v1';
export const token = 'test-session-token';
export const orderId = '100000000000000000000001';
export const otherOrderId = '100000000000000000000002';
export const orderUrl = `${api}/work-orders/${orderId}`;
export const photoUrl = 'https://photos.example.test/private/report.jpg?X-Amz-Signature=test';
export const visitStart = '2026-01-01T10:00:00.000Z';

export const technician = { id: 'technician-1', displayName: 'Alex Technician' };
export const technicianUser = { ...technician, role: 'technician', companyId: null } as const;
export const managerUser = {
  id: 'manager-1', displayName: 'Jamie Manager', role: 'manager', companyId: 'company-1',
} as const;

const scheduledWork = {
  id: orderId,
  title: 'Inspect the pump',
  scheduledStartAt: visitStart,
  scheduledEndAt: null,
};

export const inboxRequest = { ...scheduledWork, receivedAt: visitStart };
export const claimedOrder = {
  ...scheduledWork,
  status: 'claimed',
  address: '1 Test Street',
  description: 'Inspect the pump and record the pressure.',
  claimedAt: visitStart,
  technician: null,
};

export const assignedOrder = { ...scheduledWork, status: 'assigned' };
export const inProgressOrder = {
  ...assignedOrder,
  status: 'in_progress',
  address: claimedOrder.address,
  description: claimedOrder.description,
  startedAt: visitStart,
  history: [{ status: 'legacy_status', at: null, actorId: null }],
  report: null,
};
export const completedOrder = {
  ...inProgressOrder,
  status: 'completed',
  report: {
    note: 'Replaced the pump seal.',
    completedAt: '2026-01-01T10:30:00.000Z',
    photoUrl,
  },
};

export function json(data: unknown, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } });
}

export function mockFetch() {
  return jest.spyOn(globalThis, 'fetch').mockRejectedValue(new Error('Unexpected request in test'));
}

export function requestMethods(fetchMock: ReturnType<typeof mockFetch>) {
  return fetchMock.mock.calls.map(([url, options]) => `${options?.method ?? 'GET'} ${url}`);
}

export function restoreSession(
  account: { user: typeof technicianUser | typeof managerUser } | { technician: typeof technician },
  expiresAt = Date.now() + 3_600_000,
) {
  jest.mocked(SecureStore.getItemAsync).mockResolvedValueOnce(JSON.stringify({ accessToken: token, expiresAt, ...account }));
}

afterEach(() => {
  jest.restoreAllMocks();
  jest.useRealTimers();
});
