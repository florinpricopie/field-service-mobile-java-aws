import type { File } from 'expo-file-system';
import { useCallback, useEffect, useRef, useState } from 'react';
import { useSession } from '../auth/session';
import { ApiError, isSessionAccessError, type AuthenticatedRequestOptions } from '../../shared/api';
import { completeWorkOrder, getWorkOrder, startWorkOrder } from './api';
import type { WorkOrderDetail } from './work-orders';

export function useWorkOrderDetail(id: string) {
  const { session, signOut } = useSession();
  const accessToken = session?.accessToken;
  const [order, setOrder] = useState<WorkOrderDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [starting, setStarting] = useState(false);
  const [completing, setCompleting] = useState(false);
  const [error, setError] = useState('');
  const [reloadCount, setReloadCount] = useState(0);
  const requests = useRef<AbortController | null>(null);
  const sendingCompletion = useRef(false);
  const needsCompletionRefresh = useRef(false);

  const showFailure = useCallback(async (failure: unknown, fallback: string, signal: AbortSignal) => {
    if (signal.aborted) return;
    if (isSessionAccessError(failure)) {
      setOrder(null);
      try {
        await signOut();
      } catch {
        if (!signal.aborted) setError('Your session is no longer valid. Try signing out.');
      }
    } else if (failure instanceof ApiError && failure.status === 404) {
      setOrder(null);
      setError('This work order is unavailable.');
    } else {
      setError(fallback);
    }
  }, [signOut]);

  useEffect(() => {
    if (!accessToken) return;
    const controller = new AbortController();
    const { signal } = controller;
    const options = { accessToken, signal };
    requests.current = controller;

    async function load() {
      try {
        const result = await getWorkOrder(id, options);
        if (!signal.aborted) setOrder(result);
      } catch (failure) {
        await showFailure(failure, 'Could not load the work order.', signal);
      } finally {
        if (!signal.aborted) setLoading(false);
      }
    }

    void load();
    return () => {
      controller.abort();
      requests.current = null;
    };
  }, [accessToken, id, reloadCount, showFailure]);

  function reload() {
    setOrder(null);
    setError('');
    setLoading(true);
    setReloadCount((count) => count + 1);
  }

  async function start() {
    const signal = requests.current?.signal;
    if (!accessToken || !signal || signal.aborted || starting || order?.status !== 'assigned') return;
    setStarting(true);
    setError('');

    try {
      const updated = await startWorkOrder(id, { accessToken, signal });
      if (!signal.aborted) setOrder(updated);
    } catch (failure) {
      if (signal.aborted) return;
      if (failure instanceof ApiError && failure.status === 409) reload();
      else await showFailure(failure, 'Could not confirm that work started. Try again.', signal);
    } finally {
      if (!signal.aborted) setStarting(false);
    }
  }

  async function reconcileCompletion(options: AuthenticatedRequestOptions) {
    try {
      const latest = await getWorkOrder(id, options);
      if (options.signal.aborted) return null;

      needsCompletionRefresh.current = false;
      setOrder(latest);
      return latest;
    } catch (failure) {
      await showFailure(failure, 'Could not check the report status. Check your connection and try again.', options.signal);
      return null;
    }
  }

  async function complete(note: string, photo: File) {
    const signal = requests.current?.signal;
    if (!accessToken || !signal || signal.aborted || sendingCompletion.current || order?.status !== 'in_progress') return;
    sendingCompletion.current = true;
    setCompleting(true);
    setError('');
    const options = { accessToken, signal };

    try {
      if (needsCompletionRefresh.current) {
        const latest = await reconcileCompletion(options);
        if (latest?.status !== 'in_progress' || signal.aborted) return;
      }

      if (!photo.exists) {
        setError('The photo is no longer available. Take a new photo to submit the report.');
        return;
      }

      const updated = await completeWorkOrder(id, note, photo, options);
      if (!signal.aborted) setOrder(updated);
    } catch (failure) {
      if (signal.aborted) return;
      if (failure instanceof ApiError && failure.status < 500 && failure.status !== 409) {
        const message = failure.status === 413 || failure.status === 415
          ? 'The photo must be a JPEG of 5 MiB or less.'
          : 'Check the note and photo before submitting the report.';
        await showFailure(failure, message, signal);
      } else {
        needsCompletionRefresh.current = true;
        const latest = await reconcileCompletion(options);
        if (!signal.aborted && latest?.status === 'in_progress') {
          setError('Could not confirm completion. Try again.');
        }
      }
    } finally {
      sendingCompletion.current = false;
      if (!signal.aborted) setCompleting(false);
    }
  }

  return { order, loading, starting, completing, error, reload, start, complete, accessToken };
}
