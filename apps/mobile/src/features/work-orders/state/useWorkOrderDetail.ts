import { useCallback, useRef, useState } from 'react';
import { ApiError, isSessionAccessError, type AuthenticatedRequestOptions } from '../../../shared/api';
import { useSession, useSessionFocusEffect } from '../../auth';
import { getWorkOrder } from '../api/work-orders';
import type { WorkOrderDetail, WorkOrderStatus } from '../model/work-orders';

export function useWorkOrderDetail(id: string) {
  const { session, signOut } = useSession();
  const [snapshot, setSnapshot] = useState<{ order: WorkOrderDetail; signal: AbortSignal } | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [reloadCount, setReloadCount] = useState(0);
  const currentOrder = useRef<WorkOrderDetail | null>(null);
  const requests = useRef<AuthenticatedRequestOptions | null>(null);

  const updateOrder = useCallback((next: WorkOrderDetail | null) => {
    currentOrder.current = next;
    const options = requests.current;
    setSnapshot(next && options ? { order: next, signal: options.signal } : null);
  }, []);

  const showFailure = useCallback(async (failure: unknown, fallback: string, signal: AbortSignal) => {
    if (signal.aborted) return;
    if (isSessionAccessError(failure)) {
      updateOrder(null);
      try {
        await signOut();
      } catch {
        if (!signal.aborted) setError('Your session is no longer valid. Try signing out.');
      }
    } else if (failure instanceof ApiError && failure.status === 404) {
      updateOrder(null);
      setError('This work order is unavailable.');
    } else {
      setError(fallback);
    }
  }, [signOut, updateOrder]);

  useSessionFocusEffect(useCallback((options: AuthenticatedRequestOptions) => {
    const { signal } = options;
    updateOrder(null);
    setLoading(true);
    setError('');

    async function load() {
      try {
        const result = await getWorkOrder(id, options);
        if (signal.aborted) return;
        requests.current = options;
        updateOrder(result);
      } catch (failure) {
        await showFailure(failure, 'Could not load the work order.', signal);
      } finally {
        if (!signal.aborted) setLoading(false);
      }
    }

    void load();
    return () => { requests.current = null; };
  }, [id, reloadCount, showFailure, updateOrder]));

  const refreshReportPhoto = useCallback(async () => {
    const options = requests.current;
    const saved = currentOrder.current;
    if (!options || options.signal.aborted || saved?.status !== 'completed' || saved.id.toLowerCase() !== id.toLowerCase()) {
      return;
    }

    const { signal } = options;
    const stillCurrent = () => requests.current === options && !signal.aborted && currentOrder.current === saved;

    try {
      const latest = await getWorkOrder(id, options);
      if (!stillCurrent()) return;
      if (latest.report === null) throw new Error('The saved report is unavailable.');
      return latest.report.photoUrl;
    } catch (failure) {
      if (!stillCurrent()) return;
      if (isSessionAccessError(failure) || (failure instanceof ApiError && failure.status === 404)) {
        await showFailure(failure, 'Could not load the saved photo.', options.signal);
        return;
      }
      throw failure;
    }
  }, [id, showFailure]);

  function reload() {
    requests.current = null;
    updateOrder(null);
    setError('');
    setLoading(true);
    setReloadCount((count) => count + 1);
  }

  function getActionOptions(status: WorkOrderStatus) {
    const options = requests.current;
    const current = currentOrder.current;
    if (options && !options.signal.aborted && current?.status === status && current.id.toLowerCase() === id.toLowerCase()) {
      return options;
    }
  }

  const order = session && snapshot && !snapshot.signal.aborted && snapshot.order.id.toLowerCase() === id.toLowerCase()
    ? snapshot.order : null;
  return { order, loading, error, reload, refreshReportPhoto, getActionOptions, updateOrder, showFailure, setError };
}

export type WorkOrderDetailActions = Pick<ReturnType<typeof useWorkOrderDetail>,
  'getActionOptions' | 'updateOrder' | 'showFailure' | 'setError' | 'reload'>;
