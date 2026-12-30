import type { Schemas } from '../../api/client';
import type { Item, Shop, ShoppingList } from './api';

/** One change to the list, made on this phone and sent when there is signal. */
export type ListChange = Schemas['ListChange'];

/**
 * The list as it looks with one more change, before the server has it. The server's answer replaces this, so it
 * only needs to look right: an item added here stays as typed until the server reads it, and a change to an
 * item that has gone does nothing, as on the server.
 */
export function applyChange(list: ShoppingList, change: ListChange, shops: Shop[]): ShoppingList {
  const edit = (fn: (item: Item) => Item) => ({
    ...list,
    items: list.items.map((i) => (i.id === change.itemId ? fn(i) : i)),
  });
  switch (change.type) {
    case 'tick':
      return edit((i) => ({
        ...i,
        checked: !!change.checked,
        recorded: !!change.checked && !!i.ingredientId && !!(change.boughtAt ?? i.shopId),
      }));
    case 'move': {
      const shop = shops.find((s) => s.id === change.shopId);
      return edit((i) => ({
        ...i,
        shopId: change.shopId,
        shopName: shop?.name ?? i.shopName,
        tryAt: [],
        recorded: i.checked && !!i.ingredientId,
      }));
    }
    case 'keeps':
      return edit((i) => ({ ...i, keeps: !!change.keeps }));
    case 'add':
      return {
        ...list,
        items: [
          ...list.items,
          {
            id: change.itemId ?? change.changeId,
            name: change.text ?? '',
            amounts: [],
            forRecipes: [],
            checked: false,
            recorded: false,
            keeps: false,
            version: 0,
            tryAt: [],
          },
        ],
      };
    case 'remove':
      return { ...list, items: list.items.filter((i) => i.id !== change.itemId) };
    case 'finish': {
      const done = new Set(change.itemIds ?? []);
      return { ...list, items: list.items.filter((i) => !done.has(i.id)) };
    }
  }
}

export function applyChanges(list: ShoppingList, changes: ListChange[], shops: Shop[]): ShoppingList {
  return changes.reduce((l, c) => applyChange(l, c, shops), list);
}
