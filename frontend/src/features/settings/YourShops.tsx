import { useState, type FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Icon } from '../../app/icons';
import { useToast } from '../../components/toast';
import { addShop, moveShop, removeShop, useShops, type Shop } from '../shopping/api';
import '../shopping/ListPage.css';

/** The shops that show on the list, main shop first. */
export function YourShops() {
  const shops = useShops();
  const queryClient = useQueryClient();
  const toast = useToast();
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);

  async function run(action: () => Promise<Shop[]>) {
    setBusy(true);
    try {
      await action();
      return true;
    } catch (error) {
      toast(error instanceof Error ? error.message : 'Couldn’t save that. Try again.');
      return false;
    } finally {
      setBusy(false);
    }
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!text.trim()) return;
    if (await run(() => addShop(queryClient, text.trim()))) setText('');
  }

  return (
    <section className="settings-shops" aria-labelledby="shops-title">
      <div>
        <h2 id="shops-title" className="section-title">
          Your shops
        </h2>
        <p className="muted settings-lead">Only these show on your list and in ingredient help. Put your main shop first.</p>
      </div>
      {shops.isError ? (
        <p role="alert">{shops.error.message}</p>
      ) : (
        <ul className="shop-rows" aria-busy={shops.isPending}>
          {(shops.data ?? []).map((shop, i) => (
            <li key={shop.id} className="shop-row">
              <span className="shop-row-name">{shop.name}</span>
              <button
                type="button"
                className="shop-row-up"
                aria-label={`Move ${shop.name} up`}
                disabled={busy || i === 0}
                onClick={() => void run(() => moveShop(queryClient, shop.id, i - 1))}
              >
                <Icon name="up" size={20} />
              </button>
              <button
                type="button"
                className="link-button shop-row-remove"
                aria-label={`Remove ${shop.name}`}
                disabled={busy}
                onClick={() => void run(() => removeShop(queryClient, shop.id))}
              >
                Remove
              </button>
            </li>
          ))}
        </ul>
      )}
      <form className="inline-form" onSubmit={(e) => void submit(e)}>
        <input
          className="input"
          aria-label="Add a shop"
          placeholder="Add another shop"
          value={text}
          onChange={(e) => setText(e.target.value)}
        />
        <button type="submit" className="button button-secondary" disabled={busy}>
          Add
        </button>
      </form>
    </section>
  );
}
