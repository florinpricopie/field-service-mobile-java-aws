import type { File } from 'expo-file-system';
import { z } from 'zod';
import { requestAuthenticatedJson, type AuthenticatedRequestOptions } from '../../../shared/api';
import { workOrderDetailSchema, workOrderReportSchema, workOrderSummarySchema, type WorkOrderDetail } from '../model/work-orders';

const workOrdersPath = '/work-orders';
const workOrderListSchema = z.object({ workOrders: z.array(workOrderSummarySchema) });
const startedOrderSchema = workOrderDetailSchema.extend({ status: z.literal('in_progress') });
const completedOrderSchema = workOrderDetailSchema.extend({
  status: z.literal('completed'),
  report: workOrderReportSchema,
});

function workOrderPath(id: string) {
  return `${workOrdersPath}/${encodeURIComponent(id)}`;
}

function detailForOrder(id: string, schema: z.ZodType<WorkOrderDetail> = workOrderDetailSchema) {
  return schema.refine(({ id: returnedId, status, report }) =>
    returnedId.toLowerCase() === id.toLowerCase() && (status === 'completed' ? report !== null : report === null),
  );
}

export async function listAssignedWorkOrders(options: AuthenticatedRequestOptions) {
  const { workOrders } = await requestAuthenticatedJson(workOrdersPath, workOrderListSchema, options);
  return workOrders;
}

export function getWorkOrder(id: string, options: AuthenticatedRequestOptions) {
  return requestAuthenticatedJson(workOrderPath(id), detailForOrder(id), options);
}

export function startWorkOrder(id: string, options: AuthenticatedRequestOptions) {
  return requestAuthenticatedJson(`${workOrderPath(id)}/start`, detailForOrder(id, startedOrderSchema), options, { method: 'POST' });
}

export function completeWorkOrder(id: string, note: string, photo: File, options: AuthenticatedRequestOptions) {
  const body = new FormData();
  body.append('note', note);
  body.append('photo', photo);

  return requestAuthenticatedJson(
    `${workOrderPath(id)}/complete`, detailForOrder(id, completedOrderSchema), options, { method: 'POST', body }, 30_000,
  );
}
