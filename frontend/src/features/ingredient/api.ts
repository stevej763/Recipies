import { useQuery, type QueryClient } from '@tanstack/react-query';
import { api, type Schemas } from '../../api/client';

export type Help = Schemas['HelpView'];
export type Swap = Schemas['SwapView'];
export type IngredientMatch = Schemas['IngredientMatch'];

export function useHelp(ingredientId: string, recipeId?: string) {
  return useQuery({
    queryKey: ['help', ingredientId, recipeId ?? null],
    queryFn: () =>
      api<Help>(
        'GET',
        `/api/ingredients/${encodeURIComponent(ingredientId)}/help${recipeId ? `?recipeId=${encodeURIComponent(recipeId)}` : ''}`,
      ),
  });
}

export function searchIngredients(q: string) {
  return api<IngredientMatch[]>('GET', `/api/ingredients?q=${encodeURIComponent(q)}`);
}

/** Shops, swaps and merges change what recipes and the list show, as well as the panel. */
async function changed(queryClient: QueryClient) {
  await Promise.all(
    ['help', 'recipe', 'recipes', 'list', 'cupboard'].map((key) => queryClient.invalidateQueries({ queryKey: [key] })),
  );
}

export async function pinShop(queryClient: QueryClient, ingredientId: string, shopId: string) {
  await api('PUT', `/api/ingredients/${encodeURIComponent(ingredientId)}/shop-pin`, { shopId });
  await changed(queryClient);
}

export async function unpinShop(queryClient: QueryClient, ingredientId: string) {
  await api('DELETE', `/api/ingredients/${encodeURIComponent(ingredientId)}/shop-pin`);
  await changed(queryClient);
}

export async function chooseSwap(queryClient: QueryClient, recipeId: string, ingredientId: string, substitutionId: string) {
  await api('PUT', `/api/recipes/${encodeURIComponent(recipeId)}/swaps/${encodeURIComponent(ingredientId)}`, {
    substitutionId,
  });
  await changed(queryClient);
}

export async function endSwap(queryClient: QueryClient, recipeId: string, ingredientId: string) {
  await api('DELETE', `/api/recipes/${encodeURIComponent(recipeId)}/swaps/${encodeURIComponent(ingredientId)}`);
  await changed(queryClient);
}

/** True: it worked. False: it didn't, and it is hidden from now on. Null: forget the answer. */
export async function setVerdict(queryClient: QueryClient, substitutionId: string, worked: boolean | null) {
  await api('PUT', `/api/substitutions/${encodeURIComponent(substitutionId)}/verdict`, { worked });
  await changed(queryClient);
}

/** "Same as another ingredient": `goes` becomes another name for `keepId`. */
export async function mergeIngredient(queryClient: QueryClient, goes: string, keepId: string) {
  const kept = await api<IngredientMatch>('POST', `/api/ingredients/${encodeURIComponent(goes)}/merge`, { keepId });
  await changed(queryClient);
  return kept;
}

/**
 * "Ask for more ideas": swaps from AI. The answer is the panel itself, with any new swaps in it. Asked again
 * within 90 days, the server gives the same answer without asking AI.
 */
export async function askForIdeas(queryClient: QueryClient, ingredientId: string, recipeId?: string) {
  const help = await api<Help>(
    'POST',
    `/api/ingredients/${encodeURIComponent(ingredientId)}/ideas${recipeId ? `?recipeId=${encodeURIComponent(recipeId)}` : ''}`,
  );
  queryClient.setQueryData(['help', ingredientId, recipeId ?? null], help);
  await queryClient.invalidateQueries({ queryKey: ['ai'] });
  return help;
}

/** Places to buy it, from a web search by AI. */
export async function askForPlaces(queryClient: QueryClient, ingredientId: string, recipeId?: string) {
  const help = await api<Help>(
    'POST',
    `/api/ingredients/${encodeURIComponent(ingredientId)}/places${recipeId ? `?recipeId=${encodeURIComponent(recipeId)}` : ''}`,
  );
  queryClient.setQueryData(['help', ingredientId, recipeId ?? null], help);
  await queryClient.invalidateQueries({ queryKey: ['ai'] });
  return help;
}
