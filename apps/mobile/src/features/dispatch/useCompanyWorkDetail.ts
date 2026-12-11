import { useFocusEffect } from 'expo-router';
import { useCallback, useRef, useState } from 'react';
import { ApiError, isSessionAccessError, type AuthenticatedRequestOptions } from '../../shared/api';
import { useSession } from '../auth/session';
import { assignWorkOrder, getCompanyWork, listCompanyTechnicians, type CompanyTechnician, type CompanyWorkDetail } from './api';

export function useCompanyWorkDetail(id: string) {
  const { session, signOut } = useSession();
  const accessToken = session?.accessToken;
  const [order, setOrder] = useState<CompanyWorkDetail>();
  const [technicians, setTechnicians] = useState<CompanyTechnician[]>();
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [assigning, setAssigning] = useState(false);
  const [assignmentMessage, setAssignmentMessage] = useState('');
  const [refreshCount, setRefreshCount] = useState(0);
  const requests = useRef<AbortController | null>(null);
  const activeAssignment = useRef<AbortSignal | null>(null);

  const endSession = useCallback(async (signal: AbortSignal) => {
    setOrder(undefined);
    setTechnicians(undefined);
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
    setTechnicians(undefined);
    let current: CompanyWorkDetail | undefined;

    try {
      current = await getCompanyWork(id, options);
      if (signal.aborted) return;
      setOrder(current);

      if (current.status === 'claimed') {
        const team = await listCompanyTechnicians(options);
        if (!signal.aborted) setTechnicians(team);
      }
    } catch (failure) {
      if (signal.aborted) return;
      if (isSessionAccessError(failure)) {
        await endSession(signal);
        return;
      }

      if (current) {
        setLoadError('Could not load the technicians. Try again.');
      } else {
        setOrder(undefined);
        setLoadError(failure instanceof ApiError && failure.status === 404
          ? 'This work order is unavailable.'
          : 'Could not load the work order. Try again.');
      }
    } finally {
      if (!signal.aborted) setLoading(false);
    }

    return current;
  }, [id, endSession]);

  useFocusEffect(useCallback(() => {
    if (!accessToken) return;
    const controller = new AbortController();
    const { signal } = controller;
    requests.current = controller;
    setOrder(undefined);
    setAssigning(false);
    setAssignmentMessage('');
    void load({ accessToken, signal });

    return () => {
      controller.abort();
      requests.current = null;
      if (activeAssignment.current === signal) activeAssignment.current = null;
    };
  }, [accessToken, refreshCount, load]));

  function reload() {
    if (!activeAssignment.current) setRefreshCount((count) => count + 1);
  }

  async function assign(technicianId: string) {
    const signal = requests.current?.signal;
    if (!accessToken || !signal || signal.aborted || loading || activeAssignment.current ||
        order?.status !== 'claimed' || !technicians?.some(({ id }) => id === technicianId)) return;

    activeAssignment.current = signal;
    setAssigning(true);
    setAssignmentMessage('');
    const options = { accessToken, signal };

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

  return { order, technicians, loading, loadError, assigning, assignmentMessage, reload, assign };
}
