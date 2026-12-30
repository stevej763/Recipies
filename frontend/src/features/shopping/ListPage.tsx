import { useState, type FormEvent } from 'react';
import { Dialog } from '../../components/dialog';
import { useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router';
import { Icon } from '../../app/icons';
import { ApiError } from '../../api/client';
import { useToast } from '../../components/toast';
import {
  addItem,
  andList,
  capitalise,
  finishShop,
  itemAmount,
  plural,
  removeBatch,
  removeItem,
  thingsLeft,
  updateItem,
  useList,
  useShops,
  type Batch,
  type Item,
  type Shop,
  type ShoppingList,
} from './api';
import './ListPage.css';

const NOT_BOUGHT = 'Not bought before';
const AT_KEY = 'recipes.shoppingAt';

/** The shop being shopped at. Kept for this visit to the app, so it survives moving between screens. */
function useShoppingAt(shops: Shop[]) {
  const [at, setAt] = useState<string | null>(() => sessionStorage.getItem(AT_KEY));
  const choose = (id: string | null) => {
    if (id) sessionStorage.setItem(AT_KEY, id);
    else sessionStorage.removeItem(AT_KEY);
    setAt(id);
  };
  return [shops.find((s) => s.id === at) ?? null, choose] as const;
}

export function ListPage() {
  const list = useList();
  const shops = useShops();
  const queryClient = useQueryClient();
  const toast = useToast();
  const [finishing, setFinishing] = useState(false);
  const [asking, setAsking] = useState(false);
  const [at, setAt] = useShoppingAt(shops.data ?? []);

  const left = thingsLeft(list.data);
  const items = list.data?.items ?? [];
  const anyTicked = items.some((i) => i.checked);
  // Ticked with no purchase recorded, because there was no shop: asked about once, at Finish shop.
  const unknown = items.filter((i) => i.checked && !i.recorded && i.ingredientId);

  function startFinish() {
    if (unknown.length && !at) setAsking(true);
    else void finish(at?.id);
  }

  async function finish(shopId?: string) {
    setAsking(false);
    setFinishing(true);
    try {
      const answers = shopId ? unknown.map((i) => ({ itemId: i.id, shopId })) : [];
      const result = await finishShop(queryClient, answers);
      const kept = result.toCupboard.length ? ` ${capitalise(andList(result.toCupboard))} added to your cupboard.` : '';
      toast(`${plural(result.cleared, 'thing')} cleared.${kept}`);
    } catch (error) {
      toast(error instanceof Error ? error.message : 'Couldn’t finish. Try again.');
    } finally {
      setFinishing(false);
    }
  }

  return (
    <div className="page list-page">
      <div className="list-head">
        <div>
          <h1 className="page-title">Shopping list</h1>
          {list.data && (
            <p className="muted list-meta">{items.length ? `${plural(left, 'thing')} left` : 'Nothing to buy'}</p>
          )}
        </div>
        {anyTicked && (
          <button type="button" className="button button-primary" disabled={finishing} onClick={startFinish}>
            Finish shop
          </button>
        )}
      </div>

      {items.length > 0 && shops.data && <ShoppingAt shops={shops.data} at={at} onChoose={setAt} />}

      <AddSomethingElse />

      {list.isPending ? (
        <LoadingRows />
      ) : list.isError ? (
        <div className="list-problem">
          <p role="alert">{list.error.message}</p>
          <button type="button" className="button button-secondary" onClick={() => void list.refetch()}>
            Try again
          </button>
        </div>
      ) : items.length === 0 ? (
        <EmptyList />
      ) : (
        <>
          <div className="list-groups">
            {groups(items, shops.data ?? []).map((group) => (
              <ShopGroup key={group.name} name={group.name} items={group.items} shops={shops.data ?? []} at={at} />
            ))}
          </div>
          {list.data.batches.length > 0 && <RecipesOnList batches={list.data.batches} />}
        </>
      )}

      {asking && (
        <Dialog title={unknown.length === 1 ? 'Where did you get this?' : 'Where did you get these?'} onClose={() => setAsking(false)}>
          <p>{capitalise(andList(unknown.map((i) => i.name)))}. They’ll be under that shop next time.</p>
          <div className="dialog-actions">
            {(shops.data ?? []).map((shop) => (
              <button key={shop.id} type="button" className="button button-secondary" onClick={() => void finish(shop.id)}>
                {shop.name}
              </button>
            ))}
          </div>
          <div>
            <button type="button" className="link-button where-skip" onClick={() => void finish()}>
              Skip
            </button>
          </div>
        </Dialog>
      )}
    </div>
  );
}

/** Ticking records a purchase here. Tap again to stop. */
function ShoppingAt({ shops, at, onChoose }: { shops: Shop[]; at: Shop | null; onChoose: (id: string | null) => void }) {
  return (
    <div role="group" aria-label="Shopping at" className="shopping-at">
      <span className="shopping-at-label">Shopping at</span>
      {shops.map((shop) => (
        <button
          key={shop.id}
          type="button"
          className="shopping-at-shop"
          aria-pressed={at?.id === shop.id}
          onClick={() => onChoose(at?.id === shop.id ? null : shop.id)}
        >
          {shop.name}
        </button>
      ))}
    </div>
  );
}

/** Groups by shop, the biggest first and “Not bought before” last. A tie goes to the shop higher in Settings. */
function groups(items: Item[], shops: Shop[]) {
  const byShop = new Map<string, Item[]>();
  for (const item of items) {
    const name = item.shopName ?? '';
    byShop.set(name, [...(byShop.get(name) ?? []), item]);
  }
  const rank = (name: string) => {
    const i = shops.findIndex((s) => s.name === name);
    return i < 0 ? shops.length : i;
  };
  return [...byShop.entries()]
    .sort(([a, x], [b, y]) => (a === '' ? 1 : b === '' ? -1 : y.length - x.length || rank(a) - rank(b)))
    .map(([name, items]) => ({ name, items }));
}

function AddSomethingElse() {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!text.trim()) return;
    setBusy(true);
    try {
      await addItem(queryClient, text.trim());
      setText('');
    } catch (error) {
      toast(error instanceof Error ? error.message : 'Couldn’t add that. Try again.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="inline-form" onSubmit={(e) => void submit(e)}>
      <input
        className="input"
        aria-label="Add something else"
        placeholder="Add something else"
        value={text}
        onChange={(e) => setText(e.target.value)}
      />
      <button type="submit" className="button button-secondary" disabled={busy}>
        Add
      </button>
    </form>
  );
}

function ShopGroup({ name, items, shops, at }: { name: string; items: Item[]; shops: Shop[]; at: Shop | null }) {
  const unknown = name === '';
  return (
    <section className="shop-group" aria-label={unknown ? NOT_BOUGHT : name}>
      <h2 className="shop-group-title">
        <span className={unknown ? 'shop-group-label' : undefined}>{unknown ? NOT_BOUGHT : name}</span>
      </h2>
      {unknown && (
        <p className="muted shop-group-hint">
          {at
            ? `Tick these off and they’ll be under ${at.name} next time.`
            : 'When you’ve bought these, the app will remember where.'}
        </p>
      )}
      <ul className="list-rows">
        {items.map((item) => (
          <ListRow key={item.id} item={item} shops={shops} at={at} />
        ))}
      </ul>
    </section>
  );
}

function ListRow({ item, shops, at }: { item: Item; shops: Shop[]; at: Shop | null }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const amount = itemAmount(item);
  const sub =
    !item.shopId && item.tryAt.length
      ? `Try ${item.tryAt.join(' or ')}`
      : item.forRecipes.length
        ? `For ${item.forRecipes.join(', ')}`
        : 'Added by you';
  const name = capitalise(item.name);

  async function change(run: () => Promise<ShoppingList>, after?: () => void) {
    setBusy(true);
    try {
      await run();
      after?.();
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        await queryClient.invalidateQueries({ queryKey: ['list'] });
      }
      toast(error instanceof Error ? error.message : 'Couldn’t save that. Try again.');
    } finally {
      setBusy(false);
    }
  }

  function tick() {
    // Show the tick at once; the server's answer replaces it.
    queryClient.setQueryData<ShoppingList>(['list'], (list) =>
      list && { ...list, items: list.items.map((i) => (i.id === item.id ? { ...i, checked: !i.checked } : i)) },
    );
    const checked = !item.checked;
    void change(() => updateItem(queryClient, item, { checked, boughtAt: checked ? at?.id : undefined }));
  }

  function move(shop: Shop) {
    void change(
      () => updateItem(queryClient, item, { shopId: shop.id }),
      () => {
        setOpen(false);
        toast(`Moved to ${shop.name}. Tick it off there and it’ll stay under ${shop.name}.`);
      },
    );
  }

  return (
    <li className="list-row">
      <div className="list-row-main">
        <button
          type="button"
          role="checkbox"
          aria-checked={item.checked}
          className="tick-row"
          disabled={busy}
          onClick={tick}
        >
          <span className="tick-box">
            <Icon name="tick" size={18} />
          </span>
          <span className="list-row-text">
            <span className={item.checked ? 'list-row-name list-row-done' : 'list-row-name'}>{name}</span>
            {amount && <span className="list-row-amount"> {amount}</span>}
            <span className="list-row-sub">{sub}</span>
          </span>
        </button>
        <button
          type="button"
          className="link-button list-row-pick"
          aria-expanded={open}
          aria-label={item.shopName ? `Move ${item.name}` : `Set shop for ${item.name}`}
          onClick={() => setOpen((o) => !o)}
        >
          {item.shopName ? 'Move' : 'Set shop'}
        </button>
      </div>
      {open && (
        <div className="list-row-panel">
          <p className="list-row-ask">{item.shopName ? 'Move it to' : 'Where will you get it?'}</p>
          <div className="shop-choices">
            {shops.map((shop) => (
              <button
                key={shop.id}
                type="button"
                className="shop-choice"
                aria-pressed={shop.id === item.shopId}
                disabled={busy}
                onClick={() => move(shop)}
              >
                {shop.name}
              </button>
            ))}
          </div>
          {item.ingredientId && (
            <button
              type="button"
              role="checkbox"
              aria-checked={item.keeps}
              className="tick-row keeps-row"
              disabled={busy}
              onClick={() => void change(() => updateItem(queryClient, item, { keeps: !item.keeps }))}
            >
              <span className="tick-box">
                <Icon name="tick" size={18} />
              </span>
              <span>Put in the cupboard after Finish shop</span>
            </button>
          )}
          <button
            type="button"
            className="link-button"
            disabled={busy}
            onClick={() => void change(() => removeItem(queryClient, item))}
          >
            Remove from list
          </button>
        </div>
      )}
    </li>
  );
}

/** Not in the prototype: each recipe on the list, with a way to take just its share off. */
function RecipesOnList({ batches }: { batches: Batch[] }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [busy, setBusy] = useState<string | null>(null);

  async function remove(batch: Batch) {
    setBusy(batch.id);
    try {
      await removeBatch(queryClient, batch.id);
      toast(`${batch.title} taken off your list. Other recipes’ amounts are unchanged.`);
    } catch (error) {
      toast(error instanceof Error ? error.message : 'Couldn’t take it off. Try again.');
    } finally {
      setBusy(null);
    }
  }

  const repeats = new Map<string, number>();
  return (
    <section className="list-recipes" aria-labelledby="list-recipes-title">
      <h2 id="list-recipes-title" className="shop-group-title">
        Recipes on this list
      </h2>
      <ul className="list-rows">
        {batches.map((batch) => {
          const n = (repeats.get(batch.recipeId) ?? 0) + 1;
          repeats.set(batch.recipeId, n);
          const label = n > 1 ? `${batch.title}, batch ${n}` : batch.title;
          return (
            <li key={batch.id} className="list-recipe">
              <span className="list-recipe-text">
                <Link to={`/recipes/${batch.recipeId}`}>{label}</Link>
                {batch.servings != null && <span className="list-row-sub">Serves {batch.servings}</span>}
              </span>
              <button
                type="button"
                className="link-button"
                aria-label={`Take ${label} off the list`}
                disabled={busy === batch.id}
                onClick={() => void remove(batch)}
              >
                Remove
              </button>
            </li>
          );
        })}
      </ul>
    </section>
  );
}

function EmptyList() {
  return (
    <div className="list-empty">
      <p>Your list is empty. Pick a recipe and add everything it needs in one go.</p>
      <div>
        <Link to="/" className="button button-primary">
          Choose a recipe
        </Link>
      </div>
    </div>
  );
}

function LoadingRows() {
  return (
    <>
      <p className="visually-hidden" role="status">
        Loading your list
      </p>
      <ul className="list-rows" aria-hidden="true">
        {Array.from({ length: 6 }, (_, i) => (
          <li key={i} className="list-row">
            <span className="skeleton skeleton-line" style={{ width: `${50 + ((i * 13) % 35)}%`, height: 40 }} />
          </li>
        ))}
      </ul>
    </>
  );
}
