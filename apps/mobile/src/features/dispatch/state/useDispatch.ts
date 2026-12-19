import { useCallback, useRef, useState } from 'react';
import { ApiError, isSessionAccessError, type AuthenticatedRequestOptions } from '../../../shared/api';
import { useSession, useSessionFocusEffect } from '../../auth';
import { claimRequest, listAvailableRequests, listCompanyWork } from '../api/dispatch';
import type { AvailableRequest, CompanyWork } from '../model/dispatch';

const emptyDispatch: { requests: AvailableRequest[]; company: CompanyWork } = {
  requests: [],
  company: { companyName: null, workOrders: [] },
};

export function useDispatch() {
  const { signOut } = useSession();
  const [data, setData] = useState(emptyDispatch);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [claimMessage, setClaimMessage] = useState('');
  const [claimingId, setClaimingId] = useState<string | null>(null);
  const [refreshCount, setRefreshCount] = useState(0);
  const requests = useRef<AuthenticatedRequestOptions | null>(null);
  const activeClaim = useRef<AbortSignal | null>(null);

  const endSession = useCallback(async (signal: AbortSignal) => {
    setData(emptyDispatch);
    setClaimMessage('');
    try {
      await signOut();
    } catch {
      if (!signal.aborted) setLoadError('Your session is no longer valid. Try signing out.');
    }
  }, [signOut]);

  useSessionFocusEffect(useCallback((options: AuthenticatedRequestOptions) => {
    const { signal } = options;
    requests.current = options;
    setLoading(true);
    setLoadError('');
    setClaimingId(null);

    async function load() {
      try {
        const [available, company] = await Promise.all([
          listAvailableRequests(options), listCompanyWork(options),
        ]);
        if (!signal.aborted) setData({ requests: available, company });
      } catch (failure) {
        if (signal.aborted) return;
        if (isSessionAccessError(failure)) await endSession(signal);
        else setLoadError('Could not load dispatch. Check your connection and try again.');
      } finally {
        if (!signal.aborted) setLoading(false);
      }
    }

    void load();
    return () => {
      requests.current = null;
      if (activeClaim.current === signal) activeClaim.current = null;
    };
  }, [refreshCount, endSession]));

  function refresh() {
    if (!activeClaim.current) setRefreshCount((count) => count + 1);
  }

  async function claim(id: string) {
    const options = requests.current;
    if (!options || options.signal.aborted || loading || activeClaim.current) return false;
    const { signal } = options;
    activeClaim.current = signal;
    setClaimingId(id);
    setClaimMessage('');

    try {
      const claimed = await claimRequest(id, options);
      if (signal.aborted) return false;

      setLoading(true);
      setData(({ requests: available, company }) => ({
        requests: available.filter((request) => request.id !== id),
        company: { ...company, workOrders: [claimed, ...company.workOrders.filter((order) => order.id !== id)] },
      }));
      setRefreshCount((count) => count + 1);
      return true;
    } catch (failure) {
      if (signal.aborted) return false;
      if (isSessionAccessError(failure)) {
        await endSession(signal);
        return false;
      }

      if (failure instanceof ApiError && (failure.status === 409 || failure.status === 404)) {
        setData((current) => ({ ...current, requests: current.requests.filter((request) => request.id !== id) }));
        setClaimMessage('This request is no longer available.');
      } else {
        setClaimMessage('Could not confirm the claim. Check Company work before trying again.');
      }
      setRefreshCount((count) => count + 1);
      return false;
    } finally {
      if (activeClaim.current === signal) {
        activeClaim.current = null;
        if (!signal.aborted) setClaimingId(null);
      }
    }
  }

  return { ...data, loading, loadError, claimMessage, claimingId, refresh, claim };
}
