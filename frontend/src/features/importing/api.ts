import { useQuery, type QueryClient } from '@tanstack/react-query';
import { api, ApiError, type Schemas } from '../../api/client';
import type { Recipe, RecipeRequest } from '../recipe/api';

export type ImportDraft = Schemas['ImportView'];

/** A page that couldn't be used: the app offers pasting instead. */
export function shouldPasteInstead(error: unknown): error is ApiError {
  return error instanceof ApiError && error.status === 422;
}

export function importLink(url: string) {
  return api<ImportDraft>('POST', '/api/imports/link', { url });
}

export function importText(text: string) {
  return api<ImportDraft>('POST', '/api/imports/text', { text });
}

export function useImport(id: string) {
  return useQuery({
    queryKey: ['import', id],
    queryFn: () => api<ImportDraft>('GET', `/api/imports/${encodeURIComponent(id)}`),
    retry: (count, error) => !(error instanceof ApiError && error.status === 404) && count < 2,
    staleTime: Infinity, // the draft doesn't change on the server while it's being checked
  });
}

export async function saveImport(queryClient: QueryClient, id: string, body: RecipeRequest) {
  const saved = await api<Recipe>('POST', `/api/imports/${encodeURIComponent(id)}/save`, body);
  queryClient.removeQueries({ queryKey: ['import', id] });
  queryClient.setQueryData(['recipe', saved.id], saved);
  await queryClient.invalidateQueries({ queryKey: ['recipes'] });
  return saved;
}

export async function discardImport(queryClient: QueryClient, id: string) {
  await api('DELETE', `/api/imports/${encodeURIComponent(id)}`);
  queryClient.removeQueries({ queryKey: ['import', id] });
}
