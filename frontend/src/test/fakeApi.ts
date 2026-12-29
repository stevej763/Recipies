import { vi } from 'vitest';

type Reply = { status: number; body?: unknown };
type Handler = (init: RequestInit & { url: string }) => Reply;

/** Replaces fetch with handlers keyed by "METHOD /path". Unknown calls fail the test. */
export function fakeApi(handlers: Record<string, Handler | Reply>) {
  const calls: { key: string; body?: unknown; headers: Record<string, string> }[] = [];
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string, init: RequestInit = {}) => {
      const key = `${init.method ?? 'GET'} ${url}`;
      const body = typeof init.body === 'string' ? JSON.parse(init.body) : undefined;
      calls.push({ key, body, headers: (init.headers ?? {}) as Record<string, string> });
      const handler = handlers[key];
      if (!handler) throw new Error(`Unexpected request: ${key}`);
      const reply = typeof handler === 'function' ? handler({ ...init, url }) : handler;
      const isProblem = reply.status >= 400;
      return new Response(reply.body === undefined ? null : JSON.stringify(reply.body), {
        status: reply.status,
        headers: { 'Content-Type': isProblem ? 'application/problem+json' : 'application/json' },
      });
    }),
  );
  return calls;
}

export const signedIn = { 'GET /api/me': { status: 200, body: { email: 'steve@example.com' } } };
export const signedOut = { 'GET /api/me': { status: 401, body: { detail: 'Sign in to carry on.' } } };
