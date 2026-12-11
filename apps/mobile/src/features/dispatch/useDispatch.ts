import { useFocusEffect } from 'expo-router';
import { useCallback, useRef, useState } from 'react';
import { ApiError, isSessionAccessError } from '../../shared/api';
import { useSession } from '../auth/session';
import { claimRequest, listAvailableRequests, listCompanyWork, type AvailableRequest, type CompanyWork } from './api';

const emptyDispatch: { requests: AvailableRequest[]; company: CompanyWork } = {
  requests: [],
  company: { companyName: null, workOrders: [] },
};

export function useDispatch() {
  const { session, signOut } = useSession();
  const accessToken = session?.accessToken;
  const [data, setData] = useState(emptyDispatch);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [claimMessage, setClaimMessage] = useState('');
  const [claimingId, setClaimingId] = useState<string | null>(null);
  const [refreshCount, setRefreshCount] = useState(0);
  const requests = useRef<AbortController | null>(null);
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

  useFocusEffect(useCallback(() => {
    if (!accessToken) return;
    const controller = new AbortController();
    const { signal } = controller;
    const options = { accessToken, signal };
    requests.current = controller;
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
      controller.abort();
      requests.current = null;
      if (activeClaim.current === signal) activeClaim.current = null;
    };
  }, [accessToken, refreshCount, endSession]));

  function refresh() {
    if (!activeClaim.current) setRefreshCount((count) => count + 1);
  }

  async function claim(id: string) {
    const signal = requests.current?.signal;
    if (!accessToken || !signal || signal.aborted || loading || activeClaim.current) return false;
    activeClaim.current = signal;
    setClaimingId(id);
    setClaimMessage('');

    try {
      const claimed = await claimRequest(id, { accessToken, signal });
      if (signal.aborted) return false;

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
