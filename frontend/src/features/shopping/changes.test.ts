import { describe, expect, it } from 'vitest';
import { applyChange, applyChanges, type ListChange } from './changes';
import type { Item, Shop, ShoppingList } from './api';

const shops: Shop[] = [
  { id: 'aldi', name: 'Aldi' },
  { id: 'lidl', name: 'Lidl' },
];

const item = (id: string, extra: Partial<Item> = {}): Item => ({
  id,
  name: id,
  ingredientId: `ing-${id}`,
  amounts: [],
  forRecipes: [],
  checked: false,
  recorded: false,
  keeps: false,
  version: 0,
  tryAt: [],
  ...extra,
});

const list: ShoppingList = {
  items: [item('spinach', { shopId: 'aldi', shopName: 'Aldi' }), item('sumac', { tryAt: ['Tesco'] }), item('foil', { ingredientId: undefined })],
  batches: [],
};

const change = (c: Omit<ListChange, 'changeId' | 'at'>): ListChange => ({ changeId: crypto.randomUUID(), at: '2026-12-30T10:00:00Z', ...c });

const find = (l: ShoppingList, id: string) => l.items.find((i) => i.id === id);

describe('Applying a change to the phone’s copy of the list', () => {
  it('ticks, recording the purchase when the shop is known', () => {
    const ticked = applyChange(list, change({ type: 'tick', itemId: 'spinach', checked: true }), shops);
    expect(find(ticked, 'spinach')).toMatchObject({ checked: true, recorded: true });

    const noShop = applyChange(list, change({ type: 'tick', itemId: 'sumac', checked: true }), shops);
    expect(find(noShop, 'sumac')).toMatchObject({ checked: true, recorded: false });

    const shoppingAt = applyChange(list, change({ type: 'tick', itemId: 'sumac', checked: true, boughtAt: 'lidl' }), shops);
    expect(find(shoppingAt, 'sumac')).toMatchObject({ checked: true, recorded: true });

    const unticked = applyChange(ticked, change({ type: 'tick', itemId: 'spinach', checked: false }), shops);
    expect(find(unticked, 'spinach')).toMatchObject({ checked: false, recorded: false });
  });

  it('moves to a shop by name, and says whether it keeps', () => {
    const moved = applyChange(list, change({ type: 'move', itemId: 'sumac', shopId: 'lidl' }), shops);
    expect(find(moved, 'sumac')).toMatchObject({ shopId: 'lidl', shopName: 'Lidl' });

    const keeps = applyChange(list, change({ type: 'keeps', itemId: 'sumac', keeps: true }), shops);
    expect(find(keeps, 'sumac')?.keeps).toBe(true);
  });

  it('adds a row of its own as typed, and removes one', () => {
    const added = applyChange(list, change({ type: 'add', itemId: 'new-1', text: '2 lemons' }), shops);
    expect(added.items.at(-1)).toMatchObject({ id: 'new-1', name: '2 lemons', checked: false, forRecipes: [], amounts: [] });

    const removed = applyChange(added, change({ type: 'remove', itemId: 'spinach' }), shops);
    expect(removed.items.map((i) => i.id)).toEqual(['sumac', 'foil', 'new-1']);
  });

  it('finishing clears only the items it names', () => {
    const ticked = applyChanges(
      list,
      [change({ type: 'tick', itemId: 'spinach', checked: true }), change({ type: 'tick', itemId: 'sumac', checked: true })],
      shops,
    );
    const finished = applyChange(ticked, change({ type: 'finish', itemIds: ['spinach'] }), shops);
    expect(finished.items.map((i) => i.id)).toEqual(['sumac', 'foil']);
  });

  it('ignores a change to an item that has gone, and leaves the list it was given alone', () => {
    const before = JSON.stringify(list);
    const after = applyChanges(
      list,
      [change({ type: 'tick', itemId: 'gone', checked: true }), change({ type: 'tick', itemId: 'spinach', checked: true })],
      shops,
    );
    expect(after.items).toHaveLength(3);
    expect(find(after, 'spinach')?.checked).toBe(true);
    expect(JSON.stringify(list)).toBe(before);
  });
});
