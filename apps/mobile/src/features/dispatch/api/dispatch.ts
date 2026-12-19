import { z } from 'zod';
import { requestAuthenticatedJson, type AuthenticatedRequestOptions } from '../../../shared/api';
import { availableRequestSchema, companyWorkDetailSchema, companyWorkSchema } from '../model/dispatch';

const dispatchPath = '/dispatch';
const inboxSchema = z.object({ requests: z.array(availableRequestSchema) });
const companyDetailReadSchema = companyWorkDetailSchema.refine(
  (order) => order.status !== 'claimed' || order.eligibleTechnicians !== undefined,
  { path: ['eligibleTechnicians'], message: 'A claimed order requires its eligible technicians.' },
);
const claimedOrderSchema = companyWorkDetailSchema.extend({ status: z.literal('claimed') });
const assignedOrderSchema = companyWorkDetailSchema.extend({ status: z.literal('assigned') });

export async function listAvailableRequests(options: AuthenticatedRequestOptions) {
  const { requests } = await requestAuthenticatedJson(`${dispatchPath}/inbox`, inboxSchema, options);
  return requests;
}

export function listCompanyWork(options: AuthenticatedRequestOptions) {
  return requestAuthenticatedJson(`${dispatchPath}/company`, companyWorkSchema, options);
}

export function getCompanyWork(id: string, options: AuthenticatedRequestOptions) {
  return requestAuthenticatedJson(`${dispatchPath}/company/${encodeURIComponent(id)}`, companyDetailReadSchema, options);
}

export function claimRequest(id: string, options: AuthenticatedRequestOptions) {
  return requestAuthenticatedJson(
    `${dispatchPath}/${encodeURIComponent(id)}/claim`, claimedOrderSchema, options, { method: 'POST' },
  );
}

export function assignWorkOrder(id: string, technicianId: string, options: AuthenticatedRequestOptions) {
  return requestAuthenticatedJson(`${dispatchPath}/${encodeURIComponent(id)}/assign`, assignedOrderSchema, options, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ technicianId }),
  });
}
