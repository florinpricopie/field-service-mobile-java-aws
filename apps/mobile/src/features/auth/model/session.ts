import { z } from 'zod';

const accessToken = z.string().min(1);
const technician = z.object({ id: z.string(), displayName: z.string() });
const companyId = z.string().min(1);

const sessionUserSchema = z.discriminatedUnion('role', [
  technician.extend({ role: z.literal('manager'), companyId }),
  technician.extend({ role: z.literal('technician'), companyId: companyId.nullable() }),
]);

type SessionUser = z.infer<typeof sessionUserSchema>;

const accountSchema = z.object({
  user: sessionUserSchema.nullish(),
  technician: technician.nullish(),
}).transform(({ user, technician }, ctx): { user: SessionUser } => {
  if (user) return { user };
  if (technician) return { user: { ...technician, role: 'technician', companyId: null } };
  ctx.addIssue({ code: 'custom', message: 'Missing signed-in account' });
  return z.NEVER;
});

export const loginResponseSchema = z.object({
  accessToken,
  expiresIn: z.int().positive(),
}).and(accountSchema);

export const storedSessionSchema = z.object({
  accessToken,
  expiresAt: z.number(),
}).and(accountSchema);

export type LoginResponse = z.infer<typeof loginResponseSchema>;
export type Session = z.infer<typeof storedSessionSchema>;
