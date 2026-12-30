import type { components } from './schema';

export type Schemas = components['schemas'];

/** An error from the API (application/problem+json), or from not reaching it at all. */
export class ApiError extends Error {
  readonly status: number;
  /** Messages for single fields, keyed by the request's field name. */
  readonly fieldErrors: Record<string, string>;

  constructor(status: number, message: string, fieldErrors: Record<string, string> = {}) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.fieldErrors = fieldErrors;
  }
}

/**
 * Sent on window when a change is refused because this browser isn't unlocked (it was locked elsewhere, or the
 * unlock ran out), so the app can ask for the PIN again.
 */
export const LOCKED_EVENT = 'recipes:locked';

export const NO_CONNECTION = 'Couldn’t reach the app. Check your signal and try again.';
const SOMETHING_WRONG = 'Something went wrong. Try again.';

function csrfToken(): string | undefined {
  return document.cookie
    .split('; ')
    .find((c) => c.startsWith('XSRF-TOKEN='))
    ?.slice('XSRF-TOKEN='.length);
}

/** Any response from the server sets the CSRF cookie. It goes after locking, so fetch a new one. */
async function ensureCsrfToken(): Promise<string | undefined> {
  if (!csrfToken()) {
    await fetch('/api/health', { credentials: 'same-origin' }).catch(() => undefined);
  }
  return csrfToken();
}

type Method = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';

/** JSON in and out. A FormData body is sent as multipart/form-data, for photos. */
export async function api<T = void>(method: Method, path: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json, application/problem+json' };
  const isForm = body instanceof FormData;
  if (body !== undefined && !isForm) headers['Content-Type'] = 'application/json';
  if (method !== 'GET') {
    const token = await ensureCsrfToken();
    if (token) headers['X-XSRF-TOKEN'] = decodeURIComponent(token);
  }

  let response: Response;
  try {
    response = await fetch(path, {
      method,
      headers,
      credentials: 'same-origin',
      body: body === undefined ? undefined : isForm ? body : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, NO_CONNECTION);
  }

  if (response.ok) {
    if (response.status === 204) return undefined as T;
    const text = await response.text();
    return (text ? JSON.parse(text) : undefined) as T;
  }

  let problem: { detail?: string; errors?: Record<string, string> } = {};
  try {
    problem = await response.json();
  } catch {
    // Not problem+json, e.g. a proxy's error page.
  }
  const locked = response.status === 401 && method !== 'GET' && path !== '/api/session/unlock'; // a wrong PIN there is a 401 too
  if (locked) window.dispatchEvent(new Event(LOCKED_EVENT));
  throw new ApiError(response.status, problem.detail ?? SOMETHING_WRONG, problem.errors ?? {});
}
