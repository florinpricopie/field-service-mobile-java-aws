import type { ZodType } from 'zod';

const apiUrl = process.env.EXPO_PUBLIC_API_URL?.replace(/\/+$/, '');

export class ApiError extends Error {
  constructor(readonly status: number) {
    super(`API request failed (${status})`);
  }
}

export class ApiConnectionError extends Error {
  constructor() {
    super('Could not connect to the server. Check your connection and try again.');
  }
}

export class ApiConfigurationError extends Error {
  constructor() {
    super('Set EXPO_PUBLIC_API_URL to connect the app to the API.');
  }
}

class InvalidApiResponse extends Error {
  constructor() {
    super('The server returned an invalid response.');
  }
}

export function isSessionAccessError(error: unknown) {
  return error instanceof ApiError && (error.status === 401 || error.status === 403);
}

export interface AuthenticatedRequestOptions {
  accessToken: string;
  signal: AbortSignal;
}

export function requestAuthenticatedJson<T>(
  path: string, schema: ZodType<T>, { accessToken, signal }: AuthenticatedRequestOptions,
  options: Omit<RequestInit, 'signal'> = {}, timeoutMs?: number,
) {
  const headers = new Headers(options.headers);
  headers.set('Authorization', `Bearer ${accessToken}`);
  return requestJson(path, schema, { ...options, headers, signal }, timeoutMs);
}

function apiResourceUrl(path: string) {
  if (!apiUrl) throw new ApiConfigurationError();
  return `${apiUrl}${path}`;
}

export async function requestJson<T>(
  path: string, schema: ZodType<T>, options: RequestInit = {}, timeoutMs = 8_000,
): Promise<T> {
  const url = apiResourceUrl(`/api/v1${path}`);

  const controller = new AbortController();
  const abort = () => controller.abort();
  const { signal } = options;
  if (signal?.aborted) abort();
  else signal?.addEventListener('abort', abort);
  const timeout = setTimeout(abort, timeoutMs);

  try {
    if (controller.signal.aborted) throw new ApiConnectionError();
    const response = await fetch(url, { ...options, signal: controller.signal });
    if (controller.signal.aborted) throw new ApiConnectionError();
    if (!response.ok) throw new ApiError(response.status);
    const body: unknown = await response.json();
    if (controller.signal.aborted) throw new ApiConnectionError();
    const parsed = schema.safeParse(body);
    if (!parsed.success) throw new InvalidApiResponse();
    return parsed.data;
  } catch (error) {
    if (error instanceof ApiError || error instanceof ApiConnectionError || error instanceof InvalidApiResponse) throw error;
    if (error instanceof SyntaxError) throw new InvalidApiResponse();
    throw new ApiConnectionError();
  } finally {
    clearTimeout(timeout);
    signal?.removeEventListener('abort', abort);
  }
}
