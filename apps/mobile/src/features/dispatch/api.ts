import { requestAuthenticatedJson, type AuthenticatedRequestOptions } from '../../shared/api';
import type { WorkOrderSummary } from '../work-orders/work-orders';

type RequestSummary = Pick<WorkOrderSummary, 'id' | 'title' | 'scheduledStartAt' | 'scheduledEndAt'>;

export interface AvailableRequest extends RequestSummary {
  receivedAt: string;
}

export interface CompanyWorkSummary extends RequestSummary {
  status: 'claimed' | WorkOrderSummary['status'];
}

export interface CompanyWorkDetail extends CompanyWorkSummary {
  address: string;
  description: string;
  claimedAt: string | null;
  technician: CompanyTechnician | null;
}

export interface CompanyTechnician {
  id: string;
  displayName: string;
}

export interface CompanyWork {
  companyName: string | null;
  workOrders: CompanyWorkSummary[];
}

const dispatchPath = '/dispatch';

export async function listAvailableRequests(options: AuthenticatedRequestOptions) {
  const { requests } = await requestAuthenticatedJson<{ requests: AvailableRequest[] }>(`${dispatchPath}/inbox`, options);
  return requests;
}

export function listCompanyWork(options: AuthenticatedRequestOptions) {
  return requestAuthenticatedJson<CompanyWork>(`${dispatchPath}/company`, options);
}

export function getCompanyWork(id: string, options: AuthenticatedRequestOptions) {
  return requestAuthenticatedJson<CompanyWorkDetail>(`${dispatchPath}/company/${encodeURIComponent(id)}`, options);
}

export function claimRequest(id: string, options: AuthenticatedRequestOptions) {
  return requestAuthenticatedJson<CompanyWorkDetail>(
    `${dispatchPath}/${encodeURIComponent(id)}/claim`, options, { method: 'POST' },
  );
}

export async function listCompanyTechnicians(options: AuthenticatedRequestOptions) {
  const { technicians } = await requestAuthenticatedJson<{ technicians: CompanyTechnician[] }>(
    `${dispatchPath}/technicians`, options,
  );
  return technicians;
}

export function assignWorkOrder(id: string, technicianId: string, options: AuthenticatedRequestOptions) {
  return requestAuthenticatedJson<CompanyWorkDetail>(`${dispatchPath}/${encodeURIComponent(id)}/assign`, options, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ technicianId }),
  });
}
