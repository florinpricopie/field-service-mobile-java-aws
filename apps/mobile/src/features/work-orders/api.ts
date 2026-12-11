import type { File } from 'expo-file-system';
import { requestAuthenticatedJson, type AuthenticatedRequestOptions } from '../../shared/api';
import type { WorkOrderDetail, WorkOrderSummary } from './work-orders';

const workOrdersPath = '/work-orders';

function workOrderPath(id: string) {
  return `${workOrdersPath}/${encodeURIComponent(id)}`;
}

export async function listAssignedWorkOrders(options: AuthenticatedRequestOptions) {
  const { workOrders } = await requestAuthenticatedJson<{ workOrders: WorkOrderSummary[] }>(workOrdersPath, options);
  return workOrders;
}

export function getWorkOrder(id: string, options: AuthenticatedRequestOptions) {
  return requestAuthenticatedJson<WorkOrderDetail>(workOrderPath(id), options);
}

export function startWorkOrder(id: string, options: AuthenticatedRequestOptions) {
  return requestAuthenticatedJson<WorkOrderDetail>(`${workOrderPath(id)}/start`, options, { method: 'POST' });
}

export function completeWorkOrder(id: string, note: string, photo: File, options: AuthenticatedRequestOptions) {
  const body = new FormData();
  body.append('note', note);
  body.append('photo', photo);

  return requestAuthenticatedJson<WorkOrderDetail>(`${workOrderPath(id)}/complete`, options, { method: 'POST', body }, 30_000);
}
