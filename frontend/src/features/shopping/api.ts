import { useQuery, useQueryClient, type QueryClient } from '@tanstack/react-query';
import { api, type Schemas } from '../../api/client';
import { formatAmount } from '../recipe/amounts';
import { fetchList, fetchShops, LIST_KEY, serverList, serverShops, SHOPS_KEY } from './sync';

export type ShoppingList = Schemas['ListView'];
export type Item = Schemas['ItemView'];
export type Batch = Schemas['BatchView'];
export type Shop = Schemas['ShopView'];
export type Preview = Schemas['PreviewView'];
export type PreviewLine = Schemas['PreviewLine'];
export type AddResult = Schemas['AddRecipeResult'];
export type FinishResult = Schemas['FinishResult'];
export type CupboardItem = Schemas['CupboardItemView'];

const LIST = LIST_KEY;
const CUPBOARD = ['cupboard'] as const;

/** Opens from the phone's copy when there is no signal. Changes are made through changeList in sync.ts. */
export function useList() {
  const queryClient = useQueryClient();
  return useQuery({ queryKey: LIST, queryFn: () => fetchList(queryClient) });
}

export function useShops() {
  return useQuery({ queryKey: SHOPS_KEY, queryFn: fetchShops });
}

export function useCupboard() {
  return useQuery({ queryKey: CUPBOARD, queryFn: () => api<CupboardItem[]>('GET', '/api/cupboard') });
}

/** Recipes show what's on the list and in the cupboard, so they refresh after either changes. */
async function listChanged(queryClient: QueryClient, list: ShoppingList) {
  serverList(queryClient, list);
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

// --- shops

export async function addShop(queryClient: QueryClient, name: string) {
  const shops = await api<Shop[]>('POST', '/api/shops', { name });
  serverShops(queryClient, shops);
  return shops;
}

export async function moveShop(queryClient: QueryClient, shopId: string, position: number) {
  const shops = await api<Shop[]>('PATCH', `/api/shops/${encodeURIComponent(shopId)}`, { position });
  serverShops(queryClient, shops);
  return shops;
}

export async function removeShop(queryClient: QueryClient, shopId: string) {
  const shops = await api<Shop[]>('DELETE', `/api/shops/${encodeURIComponent(shopId)}`);
  serverShops(queryClient, shops);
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
