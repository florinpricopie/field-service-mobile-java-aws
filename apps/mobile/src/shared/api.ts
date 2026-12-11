const apiUrl = process.env.EXPO_PUBLIC_API_URL?.replace(/\/+$/, '');

export class ApiError extends Error {
  constructor(readonly status: number) {
    super(`API request failed (${status})`);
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
  path: string, { accessToken, signal }: AuthenticatedRequestOptions,
  options: Omit<RequestInit, 'signal'> = {}, timeoutMs?: number,
) {
  const headers = new Headers(options.headers);
  headers.set('Authorization', `Bearer ${accessToken}`);
  return requestJson<T>(path, { ...options, headers, signal }, timeoutMs);
}

export function apiResourceUrl(path: string) {
  if (!apiUrl) throw new Error('Set EXPO_PUBLIC_API_URL to connect the app to the API.');
  return `${apiUrl}${path}`;
}

export async function requestJson<T>(path: string, options: RequestInit = {}, timeoutMs = 8_000): Promise<T> {
  const url = apiResourceUrl(`/api/v1${path}`);

  const controller = new AbortController();
  const abort = () => controller.abort();
  const { signal } = options;
  if (signal?.aborted) abort();
  else signal?.addEventListener('abort', abort);
  const timeout = setTimeout(abort, timeoutMs);

  try {
    const response = await fetch(url, { ...options, signal: controller.signal });
    if (!response.ok) throw new ApiError(response.status);
    return await response.json() as T;
  } catch (error) {
    if (error instanceof ApiError) throw error;
    throw new Error('Could not connect to the server. Check your connection and try again.');
  } finally {
    clearTimeout(timeout);
    signal?.removeEventListener('abort', abort);
  }
}
