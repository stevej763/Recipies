import { vi } from 'vitest';
import type { Schemas } from '../api/client';
import type { Shop, ShoppingList } from '../features/shopping/api';
import { applyChange } from '../features/shopping/changes';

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
/** GET /api/ai: on, off (no key on the server) and with this month's allowance used up. */
export const aiOn = { 'GET /api/ai': { status: 200, body: { on: true, limitReached: false, resetsOn: '2027-01-01' } } };
export const aiOff = { 'GET /api/ai': { status: 200, body: { on: false, limitReached: false, resetsOn: '2027-01-01' } } };
export const aiLimit = { 'GET /api/ai': { status: 200, body: { on: true, limitReached: true, resetsOn: '2027-01-01' } } };
export const signedOut = { 'GET /api/me': { status: 401, body: { detail: 'Sign in to carry on.' } } };

type ListChange = Schemas['ListChange'];

/**
 * A server for the shopping list: POST /api/list/changes applies each change as the phone does (or as `apply`
 * says, for what only the server knows, such as reading "2 lemons"), and answers finish changes.
 */
export function listServer(start: ShoppingList, shops: Shop[], apply?: (change: ListChange, list: ShoppingList) => ShoppingList | undefined) {
  let current = start;
  const handlers: Record<string, Handler> = {
    'GET /api/list': () => ({ status: 200, body: current }),
    'POST /api/list/changes': (init) => {
      const { changes } = JSON.parse(init.body as string) as { changes: ListChange[] };
      const finished: Schemas['Finished'][] = [];
      for (const change of changes) {
        if (change.type === 'finish') {
          const done = current.items.filter((i) => change.itemIds?.includes(i.id));
          finished.push({ changeId: change.changeId, cleared: done.length, toCupboard: done.filter((i) => i.keeps).map((i) => i.name) });
        }
        current = apply?.(change, current) ?? applyChange(current, change, shops);
      }
      return { status: 200, body: { list: current, finished } };
    },
  };
  return { handlers, list: () => current };
}

/** Every list change sent, in order, without the ids and times the phone adds. */
export function sentChanges(calls: { key: string; body?: unknown }[]) {
  return calls
    .filter((c) => c.key === 'POST /api/list/changes')
    .flatMap((c) => (c.body as { changes: ListChange[] }).changes)
    .map((change) => {
      const rest: Partial<ListChange> = { ...change };
      delete rest.changeId;
      delete rest.at;
      return rest;
    });
}
