import type { File } from 'expo-file-system';
import { useRef, useState } from 'react';
import { ApiError, type AuthenticatedRequestOptions } from '../../../shared/api';
import { completeWorkOrder, getWorkOrder } from '../api/work-orders';
import type { WorkOrderDetailActions } from './useWorkOrderDetail';

export function useCompleteWorkOrder(id: string, { getActionOptions, updateOrder, showFailure, setError }: WorkOrderDetailActions) {
  const activeCompletion = useRef<AbortSignal | null>(null);
  const needsRefresh = useRef(false);
  const [completingSignal, setCompletingSignal] = useState<AbortSignal | null>(null);

  async function reconcile(options: AuthenticatedRequestOptions) {
    const { signal } = options;
    try {
      const latest = await getWorkOrder(id, options);
      if (signal.aborted) return null;
      updateOrder(latest);
      return latest;
    } catch (failure) {
      await showFailure(failure, 'Could not check the report status. Check your connection and try again.', signal);
      return null;
    }
  }

  async function complete(note: string, photo: File) {
    const options = getActionOptions('in_progress');
    if (!options || activeCompletion.current === options.signal) return;
    const { signal } = options;
    activeCompletion.current = signal;
    setCompletingSignal(signal);
    setError('');

    try {
      if (needsRefresh.current) {
        const latest = await reconcile(options);
        if (latest?.status !== 'in_progress' || signal.aborted) return;
      }

      if (!photo.exists) {
        setError('The photo is no longer available. Take a new photo to submit the report.');
        return;
      }

      // An interrupted upload may have committed even if the client stopped waiting.
      needsRefresh.current = true;
      const updated = await completeWorkOrder(id, note, photo, options);
      if (signal.aborted) return;
      needsRefresh.current = false;
      updateOrder(updated);
    } catch (failure) {
      if (signal.aborted) return;
      if (failure instanceof ApiError && failure.status < 500 && failure.status !== 409 && failure.status !== 408) {
        needsRefresh.current = false;
        const message = failure.status === 413 || failure.status === 415
          ? 'The photo must be a JPEG of 5 MiB or less.'
          : 'Check the note and photo before submitting the report.';
        await showFailure(failure, message, signal);
      } else {
        // Keep the flag set so another upload requires a fresh read at retry time.
        const latest = await reconcile(options);
        if (!signal.aborted && latest?.status === 'in_progress') {
          setError('Could not confirm completion. Try again.');
        }
      }
    } finally {
      if (activeCompletion.current === signal) {
        activeCompletion.current = null;
        if (!signal.aborted) setCompletingSignal(null);
      }
    }
  }

  return { complete, completing: completingSignal !== null && !completingSignal.aborted };
}
