import { useQuery, type QueryClient } from '@tanstack/react-query';
import { api, type Schemas } from '../../api/client';
import { formatAmount } from '../recipe/amounts';

export type ShoppingList = Schemas['ListView'];
export type Item = Schemas['ItemView'];
export type Batch = Schemas['BatchView'];
export type Shop = Schemas['ShopView'];
export type Preview = Schemas['PreviewView'];
export type PreviewLine = Schemas['PreviewLine'];
export type AddResult = Schemas['AddRecipeResult'];
export type FinishResult = Schemas['FinishResult'];
export type CupboardItem = Schemas['CupboardItemView'];

const LIST = ['list'] as const;
const SHOPS = ['shops'] as const;
const CUPBOARD = ['cupboard'] as const;

export function useList() {
  return useQuery({ queryKey: LIST, queryFn: () => api<ShoppingList>('GET', '/api/list') });
}

export function useShops() {
  return useQuery({ queryKey: SHOPS, queryFn: () => api<Shop[]>('GET', '/api/shops') });
}

export function useCupboard() {
  return useQuery({ queryKey: CUPBOARD, queryFn: () => api<CupboardItem[]>('GET', '/api/cupboard') });
}

/** Recipes show what's on the list and in the cupboard, so they refresh after either changes. */
async function listChanged(queryClient: QueryClient, list: ShoppingList) {
  queryClient.setQueryData(LIST, list);
  await Promise.all([
    queryClient.invalidateQueries({ queryKey: ['recipes'] }),
    queryClient.invalidateQueries({ queryKey: ['recipe'] }),
  ]);
}

async function cupboardChanged(queryClient: QueryClient, items: CupboardItem[]) {
  queryClient.setQueryData(CUPBOARD, items);
  await Promise.all([
    queryClient.invalidateQueries({ queryKey: ['recipes'] }),
    queryClient.invalidateQueries({ queryKey: ['recipe'] }),
  ]);
}

// --- the list

export function previewRecipe(recipeId: string, servings?: number, batchId?: string) {
  return api<Preview>('POST', '/api/list/preview', { recipeId, servings, batchId });
}

export async function addRecipe(
  queryClient: QueryClient,
  body: { recipeId: string; servings?: number; anotherBatch?: boolean; lineIds?: string[] },
) {
  const result = await api<AddResult>('POST', '/api/list/recipes', body);
  await listChanged(queryClient, result.list);
  return result;
}

export async function changeBatch(queryClient: QueryClient, batchId: string, lineIds: string[]) {
  const list = await api<ShoppingList>('PUT', `/api/list/batches/${encodeURIComponent(batchId)}`, { lineIds });
  await listChanged(queryClient, list);
  return list;
}

export async function removeBatch(queryClient: QueryClient, batchId: string) {
  const list = await api<ShoppingList>('DELETE', `/api/list/batches/${encodeURIComponent(batchId)}`);
  await listChanged(queryClient, list);
  return list;
}

export async function addItem(queryClient: QueryClient, text: string) {
  const list = await api<ShoppingList>('POST', '/api/list/items', { text });
  await listChanged(queryClient, list);
  return list;
}

export async function updateItem(
  queryClient: QueryClient,
  item: Item,
  change: { checked?: boolean; shopId?: string; keeps?: boolean; boughtAt?: string },
) {
  const list = await api<ShoppingList>('PATCH', `/api/list/items/${encodeURIComponent(item.id)}`, {
    version: item.version,
    ...change,
  });
  // Ticking doesn't change recipes, so only the list is replaced.
  queryClient.setQueryData(LIST, list);
  return list;
}

export async function removeItem(queryClient: QueryClient, item: Item) {
  const list = await api<ShoppingList>('DELETE', `/api/list/items/${encodeURIComponent(item.id)}`);
  await listChanged(queryClient, list);
  return list;
}

/** `shops`: the answer to “Where did you get these?”, for ticked items that had no shop. */
export async function finishShop(queryClient: QueryClient, shops: { itemId: string; shopId: string }[] = []) {
  const result = await api<FinishResult>('POST', '/api/list/finish', shops.length ? { shops } : undefined);
  await listChanged(queryClient, result.list);
  await queryClient.invalidateQueries({ queryKey: CUPBOARD });
  await queryClient.invalidateQueries({ queryKey: ['help'] });
  return result;
}

// --- shops

export async function addShop(queryClient: QueryClient, name: string) {
  const shops = await api<Shop[]>('POST', '/api/shops', { name });
  queryClient.setQueryData(SHOPS, shops);
  return shops;
}

export async function moveShop(queryClient: QueryClient, shopId: string, position: number) {
  const shops = await api<Shop[]>('PATCH', `/api/shops/${encodeURIComponent(shopId)}`, { position });
  queryClient.setQueryData(SHOPS, shops);
  return shops;
}

export async function removeShop(queryClient: QueryClient, shopId: string) {
  const shops = await api<Shop[]>('DELETE', `/api/shops/${encodeURIComponent(shopId)}`);
  queryClient.setQueryData(SHOPS, shops);
  return shops;
}

// --- cupboard

export async function addToCupboard(queryClient: QueryClient, name: string) {
  const items = await api<CupboardItem[]>('POST', '/api/cupboard', { name });
  await cupboardChanged(queryClient, items);
  return items;
}

export async function setAlwaysHave(queryClient: QueryClient, ingredientId: string, alwaysHave: boolean) {
  const items = await api<CupboardItem[]>('PUT', `/api/cupboard/${encodeURIComponent(ingredientId)}`, { alwaysHave });
  queryClient.setQueryData(CUPBOARD, items);
  return items;
}

/** "Run out": out of the cupboard and onto the list. */
export async function runOut(queryClient: QueryClient, ingredientId: string) {
  const items = await api<CupboardItem[]>(
    'DELETE',
    `/api/cupboard/${encodeURIComponent(ingredientId)}?addToList=true`,
  );
  await cupboardChanged(queryClient, items);
  await queryClient.invalidateQueries({ queryKey: LIST });
  return items;
}

// --- words

/** "Chickpeas", "’Nduja": a capital on the first letter, after any opening quote. */
export function capitalise(text: string): string {
  const i = /^[’'‘]/.test(text) ? 1 : 0;
  return text.slice(0, i) + text.charAt(i).toUpperCase() + text.slice(i + 1);
}

export function plural(n: number, word: string): string {
  return `${n} ${word}${n === 1 ? '' : 's'}`;
}

/** "a", "a and b", "a, b and c". */
export function andList(words: string[]): string {
  if (words.length < 2) return words.join('');
  return `${words.slice(0, -1).join(', ')} and ${words[words.length - 1]}`;
}

/** An item's amounts rounded for buying, such as "2 tins" or "1 + 100g". */
export function itemAmount(item: Item): string {
  return item.amounts
    .map((a) => formatAmount({ quantity: a.quantity, unit: a.unit }, 1, true))
    .filter(Boolean)
    .join(' + ');
}

/** What one recipe line will put on the list, such as "8 chicken thighs" or "600g sweet potatoes". */
export function lineText(line: PreviewLine): string {
  if (line.needsCheck || !line.name) return line.text;
  const amount = formatAmount({ quantity: line.quantity, unit: line.unit }, 1, true);
  return amount ? `${amount} ${line.name}` : line.name;
}

/** Items not yet ticked: the count on the List tab and under the title. */
export function thingsLeft(list: ShoppingList | undefined): number {
  return list ? list.items.filter((i) => !i.checked).length : 0;
}
