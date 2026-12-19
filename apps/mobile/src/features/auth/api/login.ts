import { requestJson } from '../../../shared/api';
import { loginResponseSchema } from '../model/session';

export function loginWithPassword(email: string, password: string) {
  return requestJson('/auth/login', loginResponseSchema, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password }),
  });
}
