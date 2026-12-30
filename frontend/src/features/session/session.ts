import { useQuery, type QueryClient } from '@tanstack/react-query';
import { api, ApiError, type Schemas } from '../../api/client';
import { readFromPhone, saveOnPhone } from '../../offline/phone';

/** Whether a PIN has been chosen, and whether this browser is unlocked to make changes. */
export type Session = Schemas['SessionView'];

export const sessionKey = ['session'] as const;

/** With no signal, what this phone last knew, so the shopping list still opens. */
export async function fetchSession(): Promise<Session> {
  try {
    return await remember(await api<Session>('GET', '/api/session'));
  } catch (e) {
    const saved = e instanceof ApiError && e.status === 0 ? await readFromPhone<Session>('session') : undefined;
    if (saved) return saved;
    throw e;
  }
}

async function remember(session: Session): Promise<Session> {
  await saveOnPhone('session', session);
  return session;
}

export function useSession() {
  return useQuery({ queryKey: sessionKey, queryFn: fetchSession, staleTime: 5 * 60_000, retry: false });
}

async function unlocked(queryClient: QueryClient, session: Session) {
  queryClient.setQueryData(sessionKey, await remember(session));
}

/** The first PIN, on first use. It unlocks this browser too. */
export async function choosePin(queryClient: QueryClient, pin: string) {
  await unlocked(queryClient, await api<Session>('POST', '/api/session/pin', { pin }));
}

export async function unlock(queryClient: QueryClient, pin: string) {
  await unlocked(queryClient, await api<Session>('POST', '/api/session/unlock', { pin }));
}

/**
 * Locks this browser. `then` (such as going to the start screen with JUST_LOCKED) runs before the app learns it is
 * locked, so the page being left doesn't send the browser to the start screen first, with itself as `next`. The phone's copy of the list stays, and list changes
 * not yet sent wait until it is unlocked again.
 */
export async function lock(queryClient: QueryClient, then?: () => void | Promise<void>) {
  await api('POST', '/api/session/lock');
  const session = await remember({ pinChosen: true, unlocked: false });
  await then?.();
  queryClient.setQueryData(sessionKey, session);
}

/** Router state for the start screen straight after locking, while the app may still think it is unlocked. */
export const JUST_LOCKED = { justLocked: true } as const;

/** Locks every other phone and computer. This one stays unlocked. */
export function changePin(body: Schemas['ChangePinRequest']) {
  return api('PUT', '/api/session/pin', body);
}

export { LOCKED_EVENT } from '../../api/client';

/** Where to go after unlocking: only a path in this app, never another site. */
export function safeNext(next: string | null): string {
  return next && next.startsWith('/') && !next.startsWith('//') && !next.startsWith('/\\') ? next : '/';
}

/** The read-only view of a path in the full app: a recipe, or cooking it, or else the list of recipes. */
export function viewPath(path: string): string {
  const match = /^\/recipes\/([^/?#]+)(\/cook)?(\?[^#]*)?$/.exec(path);
  if (match && match[1] !== 'new') return `/view/recipes/${match[1]}${match[2] ?? ''}${match[3] ?? ''}`;
  return '/view';
}

/** The full app's path for a read-only one, the other way round. */
export function fullPath(path: string): string {
  const rest = path.replace(/^\/view/, '');
  return rest === '' || rest.startsWith('?') ? `/${rest}` : rest;
}
