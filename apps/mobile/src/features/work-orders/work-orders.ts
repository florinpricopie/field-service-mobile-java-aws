export const statusLabels = { assigned: 'Assigned', in_progress: 'In progress', completed: 'Completed' };

export type WorkOrderStatus = keyof typeof statusLabels;

export interface WorkOrderSummary {
  id: string;
  title: string;
  status: WorkOrderStatus;
  scheduledStartAt: string;
  scheduledEndAt: string;
}

export interface WorkOrderDetail extends WorkOrderSummary {
  address: string;
  description: string;
  startedAt: string | null;
  history: { status: WorkOrderStatus; at: string; actorId: string | null }[];
  report: { note: string; completedAt: string; photoPath: string } | null;
}

const dateTime = new Intl.DateTimeFormat('en-GB', { dateStyle: 'medium', timeStyle: 'short' });

export function formatDateTime(value: string) {
  return dateTime.format(new Date(value));
}

const day = new Intl.DateTimeFormat('en-GB', { dateStyle: 'medium' });
const clock = new Intl.DateTimeFormat('en-GB', { timeStyle: 'short' });

export function formatSchedule(start: string, end: string) {
  const startTime = new Date(start);
  const endTime = new Date(end);
  const startDay = day.format(startTime);

  if (startDay === day.format(endTime)) {
    return `${startDay} · ${clock.format(startTime)}–${clock.format(endTime)}`;
  }
  return `${formatDateTime(start)} – ${formatDateTime(end)}`;
}
