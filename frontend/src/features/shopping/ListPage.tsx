import { useState, type FormEvent } from 'react';
import { Dialog } from '../../components/dialog';
import { useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router';
import { Icon } from '../../app/icons';
import { useToast } from '../../components/toast';
import {
  andList,
  capitalise,
  itemAmount,
  plural,
  removeBatch,
  thingsLeft,
  useList,
  useShops,
  type Batch,
  type Item,
  type Shop,
} from './api';
import { addedHere, changeList, finishedFor, sendWaiting, useNoSignal } from './sync';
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
  const noSignal = useNoSignal();

  const left = thingsLeft(list.data);
  const items = list.data?.items ?? [];
  const anyTicked = items.some((i) => i.checked);
  // Ticked with no purchase recorded, because there was no shop: asked about once, at Finish shop.
  const unknown = items.filter((i) => i.checked && !i.recorded && (i.ingredientId || addedHere(i.id)));

  function startFinish() {
    if (unknown.length && !at) setAsking(true);
    else void finish(at?.id);
  }

  /** Works with no signal: the phone clears what it ticked, and the server does the same when it can. */
  async function finish(shopId?: string) {
    setAsking(false);
    setFinishing(true);
    try {
      const ticked = items.filter((i) => i.checked);
      const answers = shopId ? unknown.map((i) => ({ itemId: i.id, shopId })) : [];
      const change = await changeList(queryClient, {
        type: 'finish',
        itemIds: ticked.map((i) => i.id),
        shops: answers.length ? answers : undefined,
      });
      await sendWaiting(queryClient);
      const done = finishedFor(change.changeId);
      if (done) {
        const kept = done.toCupboard.length ? ` ${capitalise(andList(done.toCupboard))} added to your cupboard.` : '';
        toast(`${plural(done.cleared, 'thing')} cleared.${kept}`);
      } else {
        const keeps = ticked.filter((i) => i.keeps).map((i) => i.name);
        const kept = keeps.length ? ` ${capitalise(andList(keeps))} will go in your cupboard when there’s signal.` : '';
        toast(`${plural(ticked.length, 'thing')} cleared.${kept}`);
      }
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

      {noSignal && (
        <p className="no-signal" role="status">
          No signal. Your ticks are saved on this phone.
        </p>
      )}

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

/** Works with no signal. It shows as typed until the server reads it, such as “2 lemons” becoming Lemons, 2. */
function AddSomethingElse() {
  const queryClient = useQueryClient();
  const [text, setText] = useState('');

  function submit(event: FormEvent) {
    event.preventDefault();
    if (!text.trim()) return;
    void changeList(queryClient, { type: 'add', itemId: crypto.randomUUID(), text: text.trim() });
    setText('');
  }

  return (
    <form className="inline-form" onSubmit={submit}>
      <input
        className="input"
        aria-label="Add something else"
        placeholder="Add something else"
        value={text}
        onChange={(e) => setText(e.target.value)}
      />
      <button type="submit" className="button button-secondary">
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

/** Each change shows at once and works with no signal; it is sent when it can be. */
function ListRow({ item, shops, at }: { item: Item; shops: Shop[]; at: Shop | null }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [open, setOpen] = useState(false);
  const amount = itemAmount(item);
  const sub =
    !item.shopId && item.tryAt.length
      ? `Try ${item.tryAt.join(' or ')}`
      : item.forRecipes.length
        ? `For ${item.forRecipes.join(', ')}`
        : 'Added by you';
  const name = capitalise(item.name);

  function tick() {
    const checked = !item.checked;
    void changeList(queryClient, { type: 'tick', itemId: item.id, checked, boughtAt: checked ? at?.id : undefined });
  }

  function move(shop: Shop) {
    void changeList(queryClient, { type: 'move', itemId: item.id, shopId: shop.id });
    setOpen(false);
    toast(`Moved to ${shop.name}. Tick it off there and it’ll stay under ${shop.name}.`);
  }

  return (
    <li className="list-row">
      <div className="list-row-main">
        <button
          type="button"
          role="checkbox"
          aria-checked={item.checked}
          className="tick-row"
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
              onClick={() => void changeList(queryClient, { type: 'keeps', itemId: item.id, keeps: !item.keeps })}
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
            onClick={() => void changeList(queryClient, { type: 'remove', itemId: item.id })}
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
                aria-label={`Remove ${label} from the list`}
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
