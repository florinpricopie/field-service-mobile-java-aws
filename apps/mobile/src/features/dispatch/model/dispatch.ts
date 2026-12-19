import { z } from 'zod';
import { workOrderSummarySchema } from '../../work-orders';

const requestSummary = workOrderSummarySchema.omit({ status: true });

export const availableRequestSchema = requestSummary.extend({
  receivedAt: z.iso.datetime(),
});

const companyWorkSummary = workOrderSummarySchema.extend({
  status: z.string(),
});

export const companyTechnicianSchema = z.object({
  id: z.string(),
  displayName: z.string(),
});

export const companyWorkDetailSchema = companyWorkSummary.extend({
  address: z.string(),
  description: z.string(),
  claimedAt: z.iso.datetime().nullable(),
  technician: companyTechnicianSchema.nullable(),
  eligibleTechnicians: z.array(companyTechnicianSchema).optional(),
});

export const companyWorkSchema = z.object({
  companyName: z.string().nullable(),
  workOrders: z.array(companyWorkSummary),
});

export type AvailableRequest = z.infer<typeof availableRequestSchema>;
export type CompanyWorkSummary = z.infer<typeof companyWorkSummary>;
export type CompanyWorkDetail = z.infer<typeof companyWorkDetailSchema>;
export type CompanyWork = z.infer<typeof companyWorkSchema>;
