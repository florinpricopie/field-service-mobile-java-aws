import { expect, jest, test } from '@jest/globals';
import { fireEvent, render, screen } from '@testing-library/react-native';
import { PermissionStatus } from 'expo';
import { File } from 'expo-file-system';
import { launchCameraAsync, requestCameraPermissionsAsync } from 'expo-image-picker';
import { SessionProvider } from '../src/features/auth';
import { WorkOrderDetailScreen } from '../src/features/work-orders';
import { completedOrder, inProgressOrder, json, mockFetch, orderId, orderUrl, restoreSession, technicianUser } from './fixtures';

jest.mock('expo-image-picker', () => ({
  launchCameraAsync: jest.fn(),
  requestCameraPermissionsAsync: jest.fn(),
}));

jest.mock('expo-image-manipulator', () => ({
  SaveFormat: { JPEG: 'jpeg' },
  ImageManipulator: {
    manipulate: (uri: string) => ({
      resize: jest.fn(),
      renderAsync: async () => ({
        saveAsync: async () => ({ uri: `${uri}.prepared.jpg` }),
        release: jest.fn(),
      }),
      release: jest.fn(),
    }),
  },
}));

test('handles permission denial, preserves a photo on camera cancel and submits a replacement', async () => {
  restoreSession({ user: technicianUser });
  const fetchMock = mockFetch()
    .mockResolvedValueOnce(json(inProgressOrder))
    .mockResolvedValueOnce(json(completedOrder));
  const firstUri = 'file:///cache/first-camera.jpg';
  const nextUri = 'file:///cache/next-camera.jpg';
  const firstPrepared = new File(`${firstUri}.prepared.jpg`);
  const nextPrepared = new File(`${nextUri}.prepared.jpg`);
  jest.mocked(requestCameraPermissionsAsync)
    .mockResolvedValueOnce({ status: PermissionStatus.DENIED, granted: false, canAskAgain: false, expires: 'never' })
    .mockResolvedValue({ status: PermissionStatus.GRANTED, granted: true, canAskAgain: true, expires: 'never' });
  jest.mocked(launchCameraAsync)
    .mockResolvedValueOnce({ canceled: false, assets: [{ uri: firstUri, width: 2_000, height: 1_500 }] })
    .mockResolvedValueOnce({ canceled: true, assets: null })
    .mockResolvedValueOnce({ canceled: false, assets: [{ uri: nextUri, width: 1_200, height: 800 }] });
  await render(<WorkOrderDetailScreen id={orderId} />, { wrapper: SessionProvider });
  await fireEvent.changeText(await screen.findByLabelText('Work note'), completedOrder.report.note);
  expect(screen.getByRole('button', { name: 'Complete work' })).toBeDisabled();

  await fireEvent.press(screen.getByRole('button', { name: 'Take photo' }));
  expect(await screen.findByRole('button', { name: 'Open settings' })).toBeOnTheScreen();
  expect(launchCameraAsync).not.toHaveBeenCalled();

  await fireEvent.press(screen.getByRole('button', { name: 'Take photo' }));
  expect(await screen.findByLabelText('Work photo preview')).toHaveProp('source', { uri: firstPrepared.uri });
  expect(new File(firstUri).exists).toBe(false);

  await fireEvent.press(screen.getByRole('button', { name: 'Retake photo' }));
  expect(screen.getByLabelText('Work photo preview')).toHaveProp('source', { uri: firstPrepared.uri });
  expect(firstPrepared.exists).toBe(true);

  await fireEvent.press(screen.getByRole('button', { name: 'Retake photo' }));
  expect(await screen.findByLabelText('Work photo preview')).toHaveProp('source', { uri: nextPrepared.uri });
  expect(firstPrepared.exists).toBe(false);

  const append = jest.spyOn(FormData.prototype, 'append');
  await fireEvent.press(screen.getByRole('button', { name: 'Complete work' }));
  expect(await screen.findByLabelText('Saved work photo')).toBeOnTheScreen();
  expect(fetchMock).toHaveBeenCalledTimes(2);
  expect(fetchMock.mock.calls[1]?.[0]).toBe(`${orderUrl}/complete`);
  expect(fetchMock.mock.calls[1]?.[1]?.body).toBeInstanceOf(FormData);
  expect(append.mock.calls).toContainEqual(['note', completedOrder.report.note]);
  expect(append.mock.calls).toContainEqual([
    'photo', expect.objectContaining({ uri: nextPrepared.uri, type: 'image/jpeg' }),
  ]);
  expect(nextPrepared.exists).toBe(false);
});
