import { useQuery, type QueryClient } from '@tanstack/react-query';
import { api, ApiError, type Schemas } from '../../api/client';

export type Me = Schemas['Me'];

export const meKey = ['me'] as const;

/** Who is signed in, or null if nobody is. */
export async function fetchMe(): Promise<Me | null> {
  try {
    return await api<Me>('GET', '/api/me');
  } catch (e) {
    if (e instanceof ApiError && e.status === 401) return null;
    throw e;
  }
}

export function useMe() {
  return useQuery({ queryKey: meKey, queryFn: fetchMe, staleTime: 5 * 60_000, retry: false });
}

export async function signIn(queryClient: QueryClient, body: Schemas['SignInRequest']) {
  const me = await api<Me>('POST', '/api/auth/login', body);
  queryClient.setQueryData(meKey, me);
  return me;
}

export async function signUp(queryClient: QueryClient, body: Schemas['SignUpRequest']) {
  const me = await api<Me>('POST', '/api/auth/signup', body);
  queryClient.setQueryData(meKey, me);
  return me;
}

/** Signs out and forgets everything this browser had loaded for the account. */
export async function signOut(queryClient: QueryClient) {
  await api('POST', '/api/auth/logout');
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
