import { keepPreviousData, useQuery, type QueryClient } from '@tanstack/react-query';
import { api, ApiError, type Schemas } from '../../api/client';

export type RecipeSummary = Schemas['RecipeSummary'];
export type Recipe = Schemas['RecipeView'];
export type IngredientLine = Schemas['IngredientLine'];
export type RecipeRequest = Schemas['RecipeRequest'];

export const SHOWS = [
  { value: 'all', label: 'All' },
  { value: 'made', label: 'Made' },
  { value: 'not-made', label: 'Not made' },
  { value: 'few-to-buy', label: 'Few to buy' },
] as const;
export type Show = (typeof SHOWS)[number]['value'];

export function useRecipes(q: string, show: Show) {
  return useQuery({
    queryKey: ['recipes', { q, show }],
    queryFn: () => {
      const params = new URLSearchParams();
      if (q) params.set('q', q);
      if (show !== 'all') params.set('show', show);
      const query = params.toString();
      return api<RecipeSummary[]>('GET', `/api/recipes${query ? `?${query}` : ''}`);
    },
    placeholderData: keepPreviousData,
  });
}

export function useRecipe(id: string) {
  return useQuery({
    queryKey: ['recipe', id],
    queryFn: () => api<Recipe>('GET', `/api/recipes/${encodeURIComponent(id)}`),
    retry: (count, error) => !(error instanceof ApiError && error.status === 404) && count < 2,
  });
}

export async function saveRecipe(queryClient: QueryClient, id: string | undefined, body: RecipeRequest) {
  const saved = id
    ? await api<Recipe>('PUT', `/api/recipes/${encodeURIComponent(id)}`, body)
    : await api<Recipe>('POST', '/api/recipes', body);
  queryClient.setQueryData(['recipe', saved.id], saved);
  await queryClient.invalidateQueries({ queryKey: ['recipes'] });
  return saved;
}

export async function deleteRecipe(queryClient: QueryClient, id: string) {
  await api('DELETE', `/api/recipes/${encodeURIComponent(id)}`);
  queryClient.removeQueries({ queryKey: ['recipe', id] });
  await queryClient.invalidateQueries({ queryKey: ['recipes'] });
}

export async function restoreRecipe(queryClient: QueryClient, id: string) {
  const restored = await api<Recipe>('POST', `/api/recipes/${encodeURIComponent(id)}/restore`);
  queryClient.setQueryData(['recipe', id], restored);
  await queryClient.invalidateQueries({ queryKey: ['recipes'] });
  return restored;
}
