import { useCallback, useRef, useState } from 'react';
import { ApiError, isSessionAccessError, type AuthenticatedRequestOptions } from '../../../shared/api';
import { useSession, useSessionFocusEffect } from '../../auth';
import { assignWorkOrder, getCompanyWork } from '../api/dispatch';
import type { CompanyWorkDetail } from '../model/dispatch';

export function useCompanyWorkDetail(id: string) {
  const { signOut } = useSession();
  const [order, setOrder] = useState<CompanyWorkDetail>();
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [assigning, setAssigning] = useState(false);
  const [assignmentMessage, setAssignmentMessage] = useState('');
  const [refreshCount, setRefreshCount] = useState(0);
  const requests = useRef<AuthenticatedRequestOptions | null>(null);
  const activeAssignment = useRef<AbortSignal | null>(null);

  const endSession = useCallback(async (signal: AbortSignal) => {
    setOrder(undefined);
    setAssignmentMessage('');
    try {
      await signOut();
    } catch {
      if (!signal.aborted) setLoadError('Your session is no longer valid. Try signing out.');
    }
  }, [signOut]);

  const load = useCallback(async (options: AuthenticatedRequestOptions) => {
    const { signal } = options;
    setLoading(true);
    setLoadError('');

    try {
      const current = await getCompanyWork(id, options);
      if (signal.aborted) return;
      setOrder(current);
      return current;
    } catch (failure) {
      if (signal.aborted) return;
      if (isSessionAccessError(failure)) {
        await endSession(signal);
        return;
      }

      setOrder(undefined);
      setLoadError(failure instanceof ApiError && failure.status === 404
        ? 'This work order is unavailable.'
        : 'Could not load the work order. Try again.');
    } finally {
      if (!signal.aborted) setLoading(false);
    }
  }, [id, endSession]);

  useSessionFocusEffect(useCallback((options: AuthenticatedRequestOptions) => {
    const { signal } = options;
    requests.current = options;
    setOrder(undefined);
    setAssigning(false);
    setAssignmentMessage('');
    void load(options);

    return () => {
      requests.current = null;
      if (activeAssignment.current === signal) activeAssignment.current = null;
    };
  }, [refreshCount, load]));

  function reload() {
    if (!activeAssignment.current) setRefreshCount((count) => count + 1);
  }

  async function assign(technicianId: string) {
    const options = requests.current;
    if (!options || options.signal.aborted || loading || activeAssignment.current ||
        order?.status !== 'claimed' || !order.eligibleTechnicians?.some(({ id }) => id === technicianId)) return;

    const { signal } = options;
    activeAssignment.current = signal;
    setAssigning(true);
    setAssignmentMessage('');

    try {
      const updated = await assignWorkOrder(id, technicianId, options);
      if (!signal.aborted) setOrder(updated);
    } catch (failure) {
      if (signal.aborted) return;
      if (isSessionAccessError(failure)) {
        await endSession(signal);
        return;
      }

      const current = await load(options);
      if (signal.aborted || current?.technician?.id === technicianId) return;
      if (current && current.status !== 'claimed') {
        setAssignmentMessage('This work order has already been assigned.');
      } else if (failure instanceof ApiError && failure.status === 404) {
        setAssignmentMessage('The work order or technician is no longer available.');
      } else {
        setAssignmentMessage('Could not confirm the assignment. Check the work order and try again.');
      }
    } finally {
      if (activeAssignment.current === signal) {
        activeAssignment.current = null;
        if (!signal.aborted) setAssigning(false);
      }
    }
  }

  return { order, loading, loadError, assigning, assignmentMessage, reload, assign };
}
