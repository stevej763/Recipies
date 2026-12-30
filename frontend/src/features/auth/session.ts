import { useQuery, type QueryClient } from '@tanstack/react-query';
import { api, ApiError, type Schemas } from '../../api/client';
import { forgetPhoneCopy, readFromPhone, rememberOwner, saveOnPhone } from '../../offline/phone';

export type Me = Schemas['Me'];

export const meKey = ['me'] as const;

/**
 * Who is signed in, or null if nobody is. With no signal, whoever was last signed in on this phone, so the
 * shopping list still opens.
 */
export async function fetchMe(): Promise<Me | null> {
  try {
    return await remember(await api<Me>('GET', '/api/me'));
  } catch (e) {
    if (e instanceof ApiError && e.status === 401) return null;
    const saved = e instanceof ApiError && e.status === 0 ? await readFromPhone<Me>('me') : undefined;
    if (saved) return saved;
    throw e;
  }
}

/** The phone's copy of the list belongs to this account; another account's is cleared. */
async function remember(me: Me): Promise<Me> {
  await rememberOwner(me.email);
  await saveOnPhone('me', me);
  return me;
}

export function useMe() {
  return useQuery({ queryKey: meKey, queryFn: fetchMe, staleTime: 5 * 60_000, retry: false });
}

export async function signIn(queryClient: QueryClient, body: Schemas['SignInRequest']) {
  const me = await remember(await api<Me>('POST', '/api/auth/login', body));
  queryClient.setQueryData(meKey, me);
  return me;
}

export async function signUp(queryClient: QueryClient, body: Schemas['SignUpRequest']) {
  const me = await remember(await api<Me>('POST', '/api/auth/signup', body));
  queryClient.setQueryData(meKey, me);
  return me;
}

/**
 * Signs out and forgets everything this browser had loaded for the account, including the phone's copy of the
 * list and any changes to it not yet sent: check waitingCount first.
 */
export async function signOut(queryClient: QueryClient) {
  await api('POST', '/api/auth/logout');
  await forgetPhoneCopy();
  queryClient.clear();
  queryClient.setQueryData(meKey, null);
}

export function changePassword(body: Schemas['ChangePasswordRequest']) {
  return api('PUT', '/api/me/password', body);
}

/** Where to go after signing in: only a path in this app, never another site. */
export function safeNext(next: string | null): string {
  return next && next.startsWith('/') && !next.startsWith('//') && !next.startsWith('/\\') ? next : '/';
}
