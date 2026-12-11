import { useFocusEffect } from 'expo-router';
import { useCallback, useState } from 'react';
import { useSession } from '../auth/session';
import { isSessionAccessError } from '../../shared/api';
import { listAssignedWorkOrders } from './api';
import type { WorkOrderSummary } from './work-orders';

export function useWorkOrders() {
  const { session, signOut } = useSession();
  const accessToken = session?.accessToken;
  const [orders, setOrders] = useState<WorkOrderSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshCount, setRefreshCount] = useState(0);
  const [error, setError] = useState('');

  useFocusEffect(useCallback(() => {
    if (!accessToken) return;
    const controller = new AbortController();
    const { signal } = controller;
    const options = { accessToken, signal };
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
    return () => controller.abort();
  }, [accessToken, refreshCount, signOut]));

  function refresh() {
    setRefreshCount((count) => count + 1);
  }

  return { orders, loading, error, refresh };
}
