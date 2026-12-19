import { useRef, useState } from 'react';
import { ApiError } from '../../../shared/api';
import { startWorkOrder } from '../api/work-orders';
import type { WorkOrderDetailActions } from './useWorkOrderDetail';

export function useStartWorkOrder(id: string, { getActionOptions, updateOrder, showFailure, setError, reload }: WorkOrderDetailActions) {
  const activeStart = useRef<AbortSignal | null>(null);
  const [startingSignal, setStartingSignal] = useState<AbortSignal | null>(null);

  async function start() {
    const options = getActionOptions('assigned');
    if (!options || activeStart.current === options.signal) return;
    const { signal } = options;
    activeStart.current = signal;
    setStartingSignal(signal);
    setError('');

    try {
      const updated = await startWorkOrder(id, options);
      if (!signal.aborted) updateOrder(updated);
    } catch (failure) {
      if (signal.aborted) return;
      if (failure instanceof ApiError && failure.status === 409) reload();
      else await showFailure(failure, 'Could not confirm that work started. Try again.', signal);
    } finally {
      if (activeStart.current === signal) {
        activeStart.current = null;
        if (!signal.aborted) setStartingSignal(null);
      }
    }
  }

  return { start, starting: startingSignal !== null && !startingSignal.aborted };
}
