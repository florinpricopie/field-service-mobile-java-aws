import { useCallback, useState } from 'react';
import { useSession, useSessionFocusEffect } from '../../auth';
import { isSessionAccessError, type AuthenticatedRequestOptions } from '../../../shared/api';
import { listAssignedWorkOrders } from '../api/work-orders';
import type { WorkOrderSummary } from '../model/work-orders';

export function useWorkOrders() {
  const { signOut } = useSession();
  const [orders, setOrders] = useState<WorkOrderSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshCount, setRefreshCount] = useState(0);
  const [error, setError] = useState('');

  useSessionFocusEffect(useCallback((options: AuthenticatedRequestOptions) => {
    const { signal } = options;
    setLoading(true);
    setError('');

    async function load() {
      try {
        const result = await listAssignedWorkOrders(options);
        if (!signal.aborted) setOrders(result);
      } catch (failure) {
        if (signal.aborted) return;
        if (isSessionAccessError(failure)) {
          setOrders([]);
          try {
            await signOut();
          } catch {
            if (!signal.aborted) setError('Your session is no longer valid. Try signing out.');
          }
        } else {
          setError('Could not load your work orders.');
        }
      } finally {
        if (!signal.aborted) setLoading(false);
      }
    }

    void load();
  }, [refreshCount, signOut]));

  function refresh() {
    setRefreshCount((count) => count + 1);
  }

  return { orders, loading, error, refresh };
}
