import { expect, test } from '@jest/globals';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { Pressable, Text } from 'react-native';
import { SessionProvider, useSession } from '../src/features/auth';
import { WorkOrderDetailScreen } from '../src/features/work-orders';
import {
  api, completedOrder, json, mockFetch, orderId, orderUrl, otherOrderId, photoUrl,
  requestMethods, restoreSession, technicianUser, token,
} from './fixtures';

const refreshedUrl = `${photoUrl}-renewed`;
const manualUrl = `${photoUrl}-manual`;

function reportWithPhoto(url: string | null) {
  return { ...completedOrder, report: { ...completedOrder.report, photoUrl: url } };
}

function renderOrder() {
  return render(<WorkOrderDetailScreen id={orderId} />, { wrapper: SessionProvider });
}

test('refreshes an expired photo once and loads the replacement directly without API credentials or caching', async () => {
  restoreSession({ user: technicianUser });
  const renewal = Promise.withResolvers<Response>();
  const fetchMock = mockFetch().mockResolvedValueOnce(json(completedOrder)).mockReturnValueOnce(renewal.promise);
  await renderOrder();

  const initial = await screen.findByLabelText('Saved work photo');
  expect(initial).toHaveProp('source', { uri: photoUrl });
  expect(initial).toHaveProp('cachePolicy', 'none');
  expect(screen.queryByTestId('report-saved-photo-loaded')).toBeNull();
  const failOldImage = initial.props.onError as () => void;
  await act(() => {
    failOldImage();
    failOldImage();
  });

  expect(screen.getByTestId('report-saved-note')).toHaveTextContent(completedOrder.report.note);
  expect(screen.getByLabelText('Refreshing photo')).toBeOnTheScreen();
  expect(requestMethods(fetchMock)).toEqual([`GET ${orderUrl}`, `GET ${orderUrl}`]);
  expect(new Headers(fetchMock.mock.calls[1]?.[1]?.headers).get('Authorization')).toBe(`Bearer ${token}`);

  await act(async () => { renewal.resolve(json(reportWithPhoto(refreshedUrl))); });
  const renewed = await screen.findByLabelText('Saved work photo');
  expect(renewed).toHaveProp('source', { uri: refreshedUrl });
  expect(renewed).toHaveProp('cachePolicy', 'none');
  await act(failOldImage);
  expect(screen.getByLabelText('Saved work photo')).toHaveProp('source', { uri: refreshedUrl });
  await fireEvent(renewed, 'load');
  expect(screen.getAllByTestId('report-saved-photo-loaded')).toHaveLength(1);
  expect(screen.getAllByLabelText('Saved work photo')).toHaveLength(1);
  expect(fetchMock).toHaveBeenCalledTimes(2);
});

test('a second image error waits for a manual reload with a fresh link and never resubmits the report', async () => {
  restoreSession({ user: technicianUser });
  const fetchMock = mockFetch().mockResolvedValueOnce(json(completedOrder))
    .mockResolvedValueOnce(json(reportWithPhoto(refreshedUrl))).mockResolvedValueOnce(json(reportWithPhoto(manualUrl)));
  await renderOrder();

  await fireEvent(await screen.findByLabelText('Saved work photo'), 'error');
  const renewed = await screen.findByLabelText('Saved work photo');
  expect(renewed).toHaveProp('source', { uri: refreshedUrl });
  await fireEvent(renewed, 'error');
  expect(screen.queryByLabelText('Saved work photo')).toBeNull();
  expect(screen.getByRole('alert')).toHaveTextContent('Could not load the saved photo.');
  expect(screen.getByTestId('report-saved-note')).toHaveTextContent(completedOrder.report.note);
  expect(fetchMock).toHaveBeenCalledTimes(2);

  await fireEvent.press(screen.getByRole('button', { name: 'Reload photo' }));
  const manuallyRefreshed = await screen.findByLabelText('Saved work photo');
  expect(manuallyRefreshed).toHaveProp('source', { uri: manualUrl });
  await fireEvent(manuallyRefreshed, 'error');
  expect(screen.getByRole('button', { name: 'Reload photo' })).toBeOnTheScreen();
  expect(requestMethods(fetchMock)).toEqual([`GET ${orderUrl}`, `GET ${orderUrl}`, `GET ${orderUrl}`]);
});

test('a missing legacy photo still displays the note and starts no renewal', async () => {
  restoreSession({ user: technicianUser });
  const fetchMock = mockFetch().mockResolvedValueOnce(json(reportWithPhoto(null)));
  await renderOrder();

  expect(await screen.findByTestId('report-saved-note')).toHaveTextContent(completedOrder.report.note);
  expect(screen.queryByLabelText('Saved work photo')).toBeNull();
  expect(screen.queryByRole('button', { name: 'Reload photo' })).toBeNull();
  expect(fetchMock).toHaveBeenCalledTimes(1);
});

test('rejects a renewal for a different order and keeps the saved report usable', async () => {
  restoreSession({ user: technicianUser });
  const fetchMock = mockFetch().mockResolvedValueOnce(json(completedOrder))
    .mockResolvedValueOnce(json({ ...reportWithPhoto(refreshedUrl), id: otherOrderId }));
  await renderOrder();

  await fireEvent(await screen.findByLabelText('Saved work photo'), 'error');
  expect(await screen.findByRole('button', { name: 'Reload photo' })).toBeOnTheScreen();
  expect(screen.getByTestId('report-saved-note')).toHaveTextContent(completedOrder.report.note);
  expect(screen.queryByLabelText('Saved work photo')).toBeNull();
  expect(fetchMock).toHaveBeenCalledTimes(2);
});

test('removes the saved report if the renewal finds that the order is no longer visible', async () => {
  restoreSession({ user: technicianUser });
  const fetchMock = mockFetch().mockResolvedValueOnce(json(completedOrder))
    .mockResolvedValueOnce(json({ message: 'Work order not found' }, 404));
  await renderOrder();

  await fireEvent(await screen.findByLabelText('Saved work photo'), 'error');
  expect(await screen.findByText('This work order is unavailable.')).toBeOnTheScreen();
  expect(screen.queryByTestId('report-saved-note')).toBeNull();
  expect(screen.queryByRole('button', { name: 'Reload photo' })).toBeNull();
  expect(fetchMock).toHaveBeenCalledTimes(2);
});
test('a late renewal is aborted on leaving the screen', async () => {
  restoreSession({ user: technicianUser });
  const renewal = Promise.withResolvers<Response>();
  const fetchMock = mockFetch().mockResolvedValueOnce(json(completedOrder)).mockReturnValueOnce(renewal.promise);
  const { unmount } = await renderOrder();
  await fireEvent(await screen.findByLabelText('Saved work photo'), 'error');
  expect(fetchMock).toHaveBeenCalledTimes(2);

  await unmount();
  expect(fetchMock.mock.calls[1]?.[1]?.signal?.aborted).toBe(true);
  await act(async () => { renewal.resolve(json(reportWithPhoto(refreshedUrl))); });
  expect(fetchMock).toHaveBeenCalledTimes(2);
});

test('a late renewal cannot replace the photo after switching work orders', async () => {
  restoreSession({ user: technicianUser });
  const renewal = Promise.withResolvers<Response>();
  const otherReport = { ...completedOrder.report, note: 'Serviced the other pump.', photoUrl: manualUrl };
  const fetchMock = mockFetch().mockResolvedValueOnce(json(completedOrder)).mockReturnValueOnce(renewal.promise)
    .mockResolvedValueOnce(json({ ...completedOrder, id: otherOrderId, report: otherReport }));
  const { rerender } = await renderOrder();
  await fireEvent(await screen.findByLabelText('Saved work photo'), 'error');
  expect(fetchMock).toHaveBeenCalledTimes(2);

  await rerender(<WorkOrderDetailScreen id={otherOrderId} />);
  expect(await screen.findByTestId('report-saved-note')).toHaveTextContent(otherReport.note);
  expect(fetchMock.mock.calls[1]?.[1]?.signal?.aborted).toBe(true);
  await act(async () => { renewal.resolve(json(reportWithPhoto(refreshedUrl))); });

  expect(screen.getByLabelText('Saved work photo')).toHaveProp('source', { uri: manualUrl });
  expect(requestMethods(fetchMock)).toEqual([`GET ${orderUrl}`, `GET ${orderUrl}`, `GET ${api}/work-orders/${otherOrderId}`]);
});

test('signing out aborts a pending photo renewal and discards its response', async () => {
  restoreSession({ user: technicianUser });
  const renewal = Promise.withResolvers<Response>();
  const fetchMock = mockFetch().mockResolvedValueOnce(json(completedOrder)).mockReturnValueOnce(renewal.promise);

  function SessionRoutes() {
    const { session, signOut } = useSession();
    return session ? (
      <>
        <Pressable accessibilityRole="button" onPress={() => { void signOut(); }}><Text>Sign out</Text></Pressable>
        <WorkOrderDetailScreen id={orderId} />
      </>
    ) : <Text>Signed out</Text>;
  }

  await render(<SessionRoutes />, { wrapper: SessionProvider });
  await fireEvent(await screen.findByLabelText('Saved work photo'), 'error');
  await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
  await fireEvent.press(screen.getByRole('button', { name: 'Sign out' }));
  expect(await screen.findByText('Signed out')).toBeOnTheScreen();
  expect(fetchMock.mock.calls[1]?.[1]?.signal?.aborted).toBe(true);
  await act(async () => { renewal.resolve(json(reportWithPhoto(refreshedUrl))); });
  expect(screen.queryByLabelText('Saved work photo')).toBeNull();
  expect(screen.queryByTestId('report-saved-note')).toBeNull();
});
