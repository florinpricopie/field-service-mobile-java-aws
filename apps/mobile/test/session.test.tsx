import { expect, jest, test } from '@jest/globals';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import * as SecureStore from 'expo-secure-store';
import { LoginScreen, SessionProvider, useSession } from '../src/features/auth';
import { WorkOrdersScreen } from '../src/features/work-orders';
import { api, assignedOrder, json, mockFetch, restoreSession, technician, technicianUser, token } from './fixtures';

function TechnicianRoutes() {
  const { session } = useSession();
  if (session === undefined) return null;
  return session ? <WorkOrdersScreen /> : <LoginScreen />;
}

function renderTechnicianRoutes() {
  return render(<TechnicianRoutes />, { wrapper: SessionProvider });
}

test('restores a legacy technician session and uses its token for the order list', async () => {
  restoreSession({ technician });
  const fetchMock = mockFetch().mockResolvedValueOnce(json({ workOrders: [assignedOrder] }));

  await renderTechnicianRoutes();

  expect(await screen.findByText(assignedOrder.title)).toBeOnTheScreen();
  expect(screen.getByText(technician.displayName)).toBeOnTheScreen();
  expect(fetchMock.mock.calls[0]?.[0]).toBe(`${api}/work-orders`);
  expect(new Headers(fetchMock.mock.calls[0]?.[1]?.headers).get('Authorization')).toBe(`Bearer ${token}`);
});

test('clears an expired stored session without starting a protected read', async () => {
  restoreSession({ user: technicianUser }, Date.now() - 1);
  const fetchMock = mockFetch();

  await renderTechnicianRoutes();

  expect(await screen.findByRole('header', { name: 'Sign in' })).toBeOnTheScreen();
  expect(SecureStore.deleteItemAsync).toHaveBeenCalledWith('field-service-session');
  expect(fetchMock).not.toHaveBeenCalled();
});

test('expires the active session and aborts its pending read', async () => {
  jest.useFakeTimers();
  restoreSession({ user: technicianUser }, Date.now() + 1_000);
  const response = Promise.withResolvers<Response>();
  const fetchMock = mockFetch().mockReturnValueOnce(response.promise);
  await renderTechnicianRoutes();
  await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(1));
  const signal = fetchMock.mock.calls[0]?.[1]?.signal;
  expect(signal?.aborted).toBe(false);

  await act(() => jest.advanceTimersByTimeAsync(1_000));

  expect(screen.getByRole('header', { name: 'Sign in' })).toBeOnTheScreen();
  expect(SecureStore.deleteItemAsync).toHaveBeenCalledWith('field-service-session');
  expect(signal?.aborted).toBe(true);

  await act(async () => { response.resolve(json({ workOrders: [assignedOrder] })); });
  expect(screen.queryByText(assignedOrder.title)).toBeNull();
});

test('a late read after logout never appears in the next technician session', async () => {
  restoreSession({ user: technicianUser });
  const oldRead = Promise.withResolvers<Response>();
  const nextUser = { ...technicianUser, id: 'technician-2', displayName: 'Morgan Technician' };
  const nextOrder = { ...assignedOrder, id: '100000000000000000000003', title: 'Replace the valve' };
  const fetchMock = mockFetch()
    .mockReturnValueOnce(oldRead.promise)
    .mockResolvedValueOnce(json({ accessToken: 'next-test-token', expiresIn: 3_600, user: nextUser }))
    .mockResolvedValueOnce(json({ workOrders: [nextOrder] }));
  await renderTechnicianRoutes();
  await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(1));
  const oldSignal = fetchMock.mock.calls[0]?.[1]?.signal;

  await fireEvent.press(screen.getByRole('button', { name: 'Sign out' }));
  expect(await screen.findByRole('header', { name: 'Sign in' })).toBeOnTheScreen();
  expect(oldSignal?.aborted).toBe(true);
  await fireEvent.press(screen.getByRole('button', { name: 'Technician demo' }));
  await fireEvent.press(screen.getByRole('button', { name: 'Sign in' }));
  expect(await screen.findByText(nextOrder.title)).toBeOnTheScreen();

  await act(async () => { oldRead.resolve(json({ workOrders: [assignedOrder] })); });

  expect(screen.getByText(nextUser.displayName)).toBeOnTheScreen();
  expect(screen.queryByText(assignedOrder.title)).toBeNull();
  expect(new Headers(fetchMock.mock.calls[2]?.[1]?.headers).get('Authorization')).toBe('Bearer next-test-token');
});
