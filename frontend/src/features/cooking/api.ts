import type { QueryClient } from '@tanstack/react-query';
import { api, type Schemas } from '../../api/client';

export type Cook = Schemas['CookView'];
export type Photo = Schemas['PhotoView'];
export type MakeAgain = NonNullable<Cook['makeAgain']>;

export const MAKE_AGAIN: { value: MakeAgain; label: string }[] = [
  { value: 'not_again', label: 'Not again' },
  { value: 'good', label: 'Good' },
  { value: 'favourite', label: 'Favourite' },
];

export function makeAgainLabel(value?: string | null): string {
  return MAKE_AGAIN.find((m) => m.value === value)?.label ?? '';
}

/** Signed-in only; the browser checks back with the app before reusing its copy. */
export function photoUrl(id: string, size: 'large' | 'small' = 'large') {
  return `/api/photos/${encodeURIComponent(id)}${size === 'small' ? '?size=small' : ''}`;
}

/** Today on this device's calendar, e.g. 2026-12-29. The server's UTC day can be a different one. */
export function today(now = new Date()): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

async function refresh(queryClient: QueryClient, recipeId: string) {
  await Promise.all([
    queryClient.invalidateQueries({ queryKey: ['recipe', recipeId] }),
    queryClient.invalidateQueries({ queryKey: ['recipes'] }),
  ]);
}

/** “I made this”: today, with the portions being shown. */
export async function logCook(queryClient: QueryClient, recipeId: string, servings?: number) {
  const cook = await api<Cook>('POST', `/api/recipes/${encodeURIComponent(recipeId)}/cooks`, {
    cookedOn: today(),
    servings,
  });
  await refresh(queryClient, recipeId);
  return cook;
}

export async function updateCook(
  queryClient: QueryClient,
  recipeId: string,
  cookId: string,
  body: Schemas['CookUpdate'],
) {
  const cook = await api<Cook>('PATCH', `/api/cooks/${encodeURIComponent(cookId)}`, body);
  await refresh(queryClient, recipeId);
  return cook;
}

export async function deleteCook(queryClient: QueryClient, recipeId: string, cookId: string) {
  await api('DELETE', `/api/cooks/${encodeURIComponent(cookId)}`);
  await refresh(queryClient, recipeId);
}

export async function uploadPhoto(queryClient: QueryClient, recipeId: string, cookId: string, photo: Blob) {
  const form = new FormData();
  form.append('file', photo, 'photo.jpg');
  const saved = await api<Photo>('POST', `/api/cooks/${encodeURIComponent(cookId)}/photos`, form);
  await refresh(queryClient, recipeId);
  return saved;
}

export async function deletePhoto(queryClient: QueryClient, recipeId: string, photoId: string) {
  await api('DELETE', `/api/photos/${encodeURIComponent(photoId)}`);
  await refresh(queryClient, recipeId);
}

/** Null goes back to the newest photo. */
export async function setCover(queryClient: QueryClient, recipeId: string, photoId: string | null) {
  await api('PUT', `/api/recipes/${encodeURIComponent(recipeId)}/cover`, { photoId });
  await refresh(queryClient, recipeId);
}
