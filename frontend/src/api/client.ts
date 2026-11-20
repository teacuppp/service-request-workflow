import type { Session } from '../types/api';

export class ApiError extends Error {
  constructor(readonly status: number, readonly fieldErrors: Record<string, string> = {}) {
    super(`Request failed (${status}).`);
  }
}

async function readResponse<T>(response: Response): Promise<T> {
  if (!response.ok) {
    if (response.status === 400) {
      const body = await response.json().catch(() => null) as { errors?: Record<string, string> } | null;
      throw new ApiError(response.status, body?.errors);
    }
    throw new ApiError(response.status);
  }
  return response.json() as Promise<T>;
}

export async function getJson<T>(path: string, signal: AbortSignal): Promise<T> {
  return readResponse<T>(await fetch(path, {
    credentials: 'same-origin',
    headers: { Accept: 'application/json' },
    signal,
  }));
}

export async function writeJson<T>(
  path: string, method: 'POST' | 'PATCH', body: object, csrf: Session['csrf'], expectedStatus?: number,
): Promise<T> {
  const response = await fetch(path, {
    method,
    credentials: 'same-origin',
    headers: { Accept: 'application/json', 'Content-Type': 'application/json', [csrf.headerName]: csrf.token },
    body: JSON.stringify(body),
  });
  if (response.ok && expectedStatus !== undefined && response.status !== expectedStatus) {
    throw new ApiError(response.status);
  }
  return readResponse<T>(response);
}
