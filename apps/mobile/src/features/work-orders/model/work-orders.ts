import { z } from 'zod';

export const workOrderStatusSchema = z.enum(['assigned', 'in_progress', 'completed']);
export type WorkOrderStatus = z.infer<typeof workOrderStatusSchema>;

export const statusLabels = {
  assigned: 'Assigned',
  in_progress: 'In progress',
  completed: 'Completed',
} satisfies Record<WorkOrderStatus, string>;

export const workOrderSummarySchema = z.object({
  id: z.string().regex(/^[a-f\d]{24}$/i),
  title: z.string(),
  status: workOrderStatusSchema,
  scheduledStartAt: z.iso.datetime().nullable(),
  scheduledEndAt: z.iso.datetime().nullable(),
});

const localPhotoHosts = new Set(['localhost', '127.0.0.1', '[::1]', '10.0.2.2']);
const reportPhotoUrlSchema = z.string().refine((value) => {
  const authority = /^https?:\/\/([^/?#]+)/i.exec(value)?.[1];
  if (!authority || authority.includes('@')) return false;
  for (const character of value) {
    if (character <= ' ' || character === '\x7f' || character === '\\') return false;
  }
  try {
    const url = new URL(value);
    return !!url.hostname && !url.username && !url.password && (url.protocol === 'https:'
      || (__DEV__ && url.protocol === 'http:' && localPhotoHosts.has(url.hostname)));
  } catch {
    return false;
  }
});

export const workOrderReportSchema = z.object({
  note: z.string(),
  completedAt: z.iso.datetime(),
  photoUrl: reportPhotoUrlSchema.nullable(),
});

export const workOrderDetailSchema = workOrderSummarySchema.extend({
  address: z.string(),
  description: z.string(),
  startedAt: z.iso.datetime().nullable(),
  history: z.array(z.object({
    status: z.string(),
    at: z.iso.datetime().nullable(),
    actorId: z.string().nullable(),
  })),
  report: workOrderReportSchema.nullable(),
});

export type WorkOrderSummary = z.infer<typeof workOrderSummarySchema>;
export type WorkOrderDetail = z.infer<typeof workOrderDetailSchema>;

const dateTime = new Intl.DateTimeFormat('en-GB', { dateStyle: 'medium', timeStyle: 'short' });

export function formatDateTime(value: string) {
  return dateTime.format(new Date(value));
}

const day = new Intl.DateTimeFormat('en-GB', { dateStyle: 'medium' });
const clock = new Intl.DateTimeFormat('en-GB', { timeStyle: 'short' });

export function formatSchedule(start: string | null, end: string | null) {
  if (!start) return end ? `Ends ${formatDateTime(end)}` : 'Schedule unavailable';
  if (!end) return formatDateTime(start);

  const startTime = new Date(start);
  const endTime = new Date(end);
  const startDay = day.format(startTime);

  if (startDay === day.format(endTime)) {
    return `${startDay} · ${clock.format(startTime)}–${clock.format(endTime)}`;
  }
  return `${formatDateTime(start)} – ${formatDateTime(end)}`;
}
