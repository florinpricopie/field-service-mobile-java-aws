import { expect, jest, test } from '@jest/globals';
import { act, renderHook, waitFor } from '@testing-library/react-native';
import { File } from 'expo-file-system';
import { SessionProvider } from '../src/features/auth';
import { useCompleteWorkOrder } from '../src/features/work-orders/state/useCompleteWorkOrder';
import { useStartWorkOrder } from '../src/features/work-orders/state/useStartWorkOrder';
import { useWorkOrderDetail } from '../src/features/work-orders/state/useWorkOrderDetail';
import {
  completedOrder, inProgressOrder, json, mockFetch, orderId, orderUrl,
  requestMethods, restoreSession, technicianUser,
} from './fixtures';

function renderOrder() {
  return renderHook(() => {
    const detail = useWorkOrderDetail(orderId);
    return { ...detail, ...useStartWorkOrder(orderId, detail), ...useCompleteWorkOrder(orderId, detail) };
  }, { wrapper: SessionProvider });
}

test('a double start sends one POST and a conflict reloads the detail', async () => {
  restoreSession({ user: technicianUser });
  const fetchMock = mockFetch()
    .mockResolvedValueOnce(json({ ...inProgressOrder, status: 'assigned', startedAt: null }))
    .mockResolvedValueOnce(json({ message: 'Already started' }, 409))
    .mockResolvedValueOnce(json(inProgressOrder));
  const { result } = await renderOrder();
  await waitFor(() => expect(result.current.order?.status).toBe('assigned'));

  await act(async () => {
    await Promise.all([result.current.start(), result.current.start()]);
  });

  await waitFor(() => expect(result.current.order?.status).toBe('in_progress'));
  expect(result.current.starting).toBe(false);
  expect(requestMethods(fetchMock)).toEqual([
    `GET ${orderUrl}`, `POST ${orderUrl}/start`, `GET ${orderUrl}`,
  ]);
});

test('double completion submits once and reads a saved report after the acknowledgement is lost', async () => {
  restoreSession({ user: technicianUser });
  const upload = Promise.withResolvers<Response>();
  const fetchMock = mockFetch()
    .mockResolvedValueOnce(json(inProgressOrder))
    .mockReturnValueOnce(upload.promise)
    .mockResolvedValueOnce(json(completedOrder));
  const { result } = await renderOrder();
  await waitFor(() => expect(result.current.order?.status).toBe('in_progress'));
  const photo = new File('file:///cache/lost-response.jpg');

  await act(async () => {
    const first = result.current.complete(completedOrder.report.note, photo);
    const duplicate = result.current.complete(completedOrder.report.note, photo);
    upload.reject(new Error('Connection closed after upload'));
    await Promise.all([first, duplicate]);
  });

  expect(result.current.order?.report).toEqual(completedOrder.report);
  expect(result.current.completing).toBe(false);
  expect(result.current.error).toBe('');
  await act(() => result.current.complete(completedOrder.report.note, photo));
  expect(requestMethods(fetchMock)).toEqual([
    `GET ${orderUrl}`, `POST ${orderUrl}/complete`, `GET ${orderUrl}`,
  ]);
});

test('after a timeout, retry requires a valid status read before another upload', async () => {
  jest.useFakeTimers();
  restoreSession({ user: technicianUser });
  const fetchMock = mockFetch()
    .mockResolvedValueOnce(json(inProgressOrder))
    .mockImplementationOnce((_url, options) => new Promise<Response>((_resolve, reject) => {
      options?.signal?.addEventListener('abort', () => reject(new Error('Upload timed out')), { once: true });
    }))
    .mockResolvedValueOnce(json({ message: 'Read failed' }, 503))
    .mockResolvedValueOnce(json({ ...inProgressOrder, history: 'malformed' }))
    .mockResolvedValueOnce(json(inProgressOrder))
    .mockResolvedValueOnce(json(completedOrder));
  const { result } = await renderOrder();
  await waitFor(() => expect(result.current.order?.status).toBe('in_progress'));
  const photo = new File('file:///cache/retry.jpg');
  const note = completedOrder.report.note;

  await act(async () => {
    const pending = result.current.complete(note, photo);
    await jest.advanceTimersByTimeAsync(30_000);
    await pending;
  });

  expect(fetchMock.mock.calls[1]?.[1]?.signal?.aborted).toBe(true);
  expect(result.current.error).toContain('Could not check the report status');
  await act(() => result.current.complete(note, photo));
  expect(requestMethods(fetchMock)).toEqual([
    `GET ${orderUrl}`, `POST ${orderUrl}/complete`, `GET ${orderUrl}`, `GET ${orderUrl}`,
  ]);
  expect(result.current.order?.status).toBe('in_progress');

  await act(() => result.current.complete(note, photo));

  expect(result.current.order?.report).toEqual(completedOrder.report);
  expect(requestMethods(fetchMock).slice(4)).toEqual([`GET ${orderUrl}`, `POST ${orderUrl}/complete`]);
});

test('leaving the detail aborts its pending read even if the response still arrives', async () => {
  restoreSession({ user: technicianUser });
  const response = Promise.withResolvers<Response>();
  const fetchMock = mockFetch().mockReturnValueOnce(response.promise);
  const { result, unmount } = await renderOrder();
  await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(1));
  const signal = fetchMock.mock.calls[0]?.[1]?.signal;

  await unmount();
  expect(signal?.aborted).toBe(true);
  await act(async () => { response.resolve(json(inProgressOrder)); });
  expect(result.current.order).toBeNull();
});
