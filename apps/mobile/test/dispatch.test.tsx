import { expect, test } from '@jest/globals';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { SessionProvider } from '../src/features/auth';
import { CompanyWorkDetailScreen, DispatchScreen } from '../src/features/dispatch';
import {
  api, claimedOrder, inboxRequest, json, managerUser, mockFetch, orderId, requestMethods, restoreSession, technician,
} from './fixtures';

test('a lost claim removes the request and refreshes the inbox and company work', async () => {
  restoreSession({ user: managerUser });
  const emptyCompany = { companyName: 'Test Dispatch', workOrders: [] };
  const fetchMock = mockFetch()
    .mockResolvedValueOnce(json({ requests: [inboxRequest] }))
    .mockResolvedValueOnce(json(emptyCompany))
    .mockResolvedValueOnce(json({ message: 'Someone claimed it' }, 409))
    .mockResolvedValueOnce(json({ requests: [] }))
    .mockResolvedValueOnce(json(emptyCompany));

  await render(<DispatchScreen />, { wrapper: SessionProvider });
  await fireEvent.press(await screen.findByRole('button', { name: `Claim ${inboxRequest.title}` }));

  expect(await screen.findByText('This request is no longer available.')).toBeOnTheScreen();
  expect(await screen.findByText('No requests are available.')).toBeOnTheScreen();
  expect(screen.queryByRole('button', { name: `Claim ${inboxRequest.title}` })).toBeNull();
  expect(requestMethods(fetchMock)).toEqual([
    `GET ${api}/dispatch/inbox`,
    `GET ${api}/dispatch/company`,
    `POST ${api}/dispatch/${orderId}/claim`,
    `GET ${api}/dispatch/inbox`,
    `GET ${api}/dispatch/company`,
  ]);
});

test('assignment uses the technicians from detail and recovers from a conflict', async () => {
  restoreSession({ user: managerUser });
  const currentAssignee = { id: 'other-technician', displayName: 'Morgan Technician' };
  const fetchMock = mockFetch()
    .mockResolvedValueOnce(json({ ...claimedOrder, eligibleTechnicians: [technician] }))
    .mockResolvedValueOnce(json({ message: 'Assignment conflict' }, 409))
    .mockResolvedValueOnce(json({ ...claimedOrder, status: 'assigned', technician: currentAssignee }));

  await render(<CompanyWorkDetailScreen id={orderId} />, { wrapper: SessionProvider });
  await fireEvent.press(await screen.findByRole('radio', { name: technician.displayName }));
  await fireEvent.press(screen.getByRole('button', { name: 'Assign technician' }));

  expect(await screen.findByText(currentAssignee.displayName)).toBeOnTheScreen();
  await waitFor(() => expect(screen.getByText('This work order has already been assigned.')).toBeOnTheScreen());
  expect(screen.queryByRole('button', { name: 'Assign technician' })).toBeNull();
  expect(requestMethods(fetchMock)).toEqual([
    `GET ${api}/dispatch/company/${orderId}`,
    `POST ${api}/dispatch/${orderId}/assign`,
    `GET ${api}/dispatch/company/${orderId}`,
  ]);
  expect(fetchMock.mock.calls[1]?.[1]?.body).toBe(JSON.stringify({ technicianId: technician.id }));
});

test('a claimed order with an empty roster shows an empty state from one request', async () => {
  restoreSession({ user: managerUser });
  const fetchMock = mockFetch().mockResolvedValueOnce(json({ ...claimedOrder, eligibleTechnicians: [] }));

  await render(<CompanyWorkDetailScreen id={orderId} />, { wrapper: SessionProvider });

  expect(await screen.findByText('No technicians are available for this company.')).toBeOnTheScreen();
  expect(screen.queryByRole('button', { name: 'Assign technician' })).toBeNull();
  expect(requestMethods(fetchMock)).toEqual([`GET ${api}/dispatch/company/${orderId}`]);
});
