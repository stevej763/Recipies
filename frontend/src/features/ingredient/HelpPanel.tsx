import { useState, type FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Dialog } from '../../components/dialog';
import { useToast } from '../../components/toast';
import { shortDate } from '../recipe/text';
import { andList, capitalise, useShops } from '../shopping/api';
import {
  chooseSwap,
  endSwap,
  mergeIngredient,
  pinShop,
  searchIngredients,
  unpinShop,
  useHelp,
  type Help,
  type IngredientMatch,
  type Swap,
} from './api';
import './HelpPanel.css';

type Props = {
  ingredientId: string;
  /** The name as the recipe has it, for the title while loading. */
  name: string;
  /** With a recipe, swaps can be used for its next cook. */
  recipe?: { id: string; title: string };
  onClose: () => void;
};

/**
 * Find or swap. Sections follow the prototype: where you bought it, swaps from the cupboard, where it is
 * commonly stocked, shops' own search pages, other swaps. Each place says how it is known; none is live stock.
 */
export function HelpPanel({ ingredientId, name, recipe, onClose }: Props) {
  const help = useHelp(ingredientId, recipe?.id);
  const title = capitalise(help.data?.name ?? name);
  const intro = help.data ? (help.data.description ?? (recipe ? `For ${recipe.title}.` : undefined)) : undefined;

  return (
    <Dialog title={title} intro={intro} side onClose={onClose}>
      {help.isPending ? (
        <>
          <p className="visually-hidden" role="status">
            Loading
          </p>
          <span className="skeleton skeleton-line" style={{ height: 120 }} aria-hidden="true" />
        </>
      ) : help.isError ? (
        <p role="alert">{help.error.message}</p>
      ) : (
        <HelpSections help={help.data} recipe={recipe} onClose={onClose} />
      )}
    </Dialog>
  );
}

function HelpSections({ help, recipe, onClose }: { help: Help; recipe?: Props['recipe']; onClose: () => void }) {
  const fromCupboard = help.swaps.filter((s) => s.inCupboard);
  const others = help.swaps.filter((s) => !s.inCupboard);
  return (
    <>
      <Bought help={help} />
      {fromCupboard.length > 0 && (
        <section className="help-section">
          <h2 className="help-heading help-heading-ruled">Use what you have</h2>
          {fromCupboard.map((swap) => (
            <SwapBlock key={swap.id} swap={swap} help={help} recipe={recipe} onClose={onClose} />
          ))}
        </section>
      )}
      {help.stocked.length > 0 && (
        <section className="help-label">
          <h2 className="help-heading">Commonly stocked at</h2>
          <ul className="help-places">
            {help.stocked.map((place) => (
              <li key={place.shopName}>
                <b>{place.shopName}</b>
                {place.where && <span>{place.where}</span>}
              </li>
            ))}
          </ul>
          <p className="help-small">
            A guide, not live stock.{' '}
            {help.reviewedOn ? `Checked ${shortDate(help.reviewedOn)}.` : 'This guide entry hasn’t been checked yet.'}
          </p>
        </section>
      )}
      {help.links.length > 0 && (
        <section className="help-section">
          <h2 className="help-heading help-heading-gap">Check a shop’s website</h2>
          <div className="help-links">
            {help.links.map((link) => (
              <a key={link.shopName} href={link.url} target="_blank" rel="noopener noreferrer" className="help-link">
                {link.shopName}
                <span className="visually-hidden"> (opens in a new tab)</span>
              </a>
            ))}
          </div>
        </section>
      )}
      {others.length > 0 && (
        <section className="help-section">
          <h2 className="help-heading help-heading-ruled">Other swaps</h2>
          {others.map((swap) => (
            <SwapBlock key={swap.id} swap={swap} help={help} recipe={recipe} onClose={onClose} />
          ))}
        </section>
      )}
      <PinShop help={help} />
      <SameAs help={help} onClose={onClose} />
    </>
  );
}

/** "You bought it at", and the shop the list uses and why. The reason isn't drawn in the prototype. */
function Bought({ help }: { help: Help }) {
  if (!help.bought.length && !help.suggestion) return null;
  return (
    <section className="help-section">
      {help.bought.length > 0 && (
        <div className="help-label">
          <h2 className="help-heading">You bought it at</h2>
          <ul className="help-places">
            {help.bought.map((b) => (
              <li key={b.shopId}>
                <b>{b.shopName}</b>
                <span>
                  {b.times === 1 ? 'Once' : `${b.times} times`}, last on {shortDate(b.lastOn)}
                </span>
              </li>
            ))}
          </ul>
        </div>
      )}
      {help.suggestion && <p>Your list puts it under {help.suggestion.reason}.</p>}
    </section>
  );
}

/** Pinning a shop, which always wins over what was learned. Not drawn in the prototype. */
function PinShop({ help }: { help: Help }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const shops = useShops();
  const [choosing, setChoosing] = useState(false);
  const [busy, setBusy] = useState(false);
  const pinned = help.suggestion?.pinned ?? false;

  async function run(work: () => Promise<void>, done: string) {
    setBusy(true);
    try {
      await work();
      setChoosing(false);
      toast(done);
    } catch (error) {
      toast(error instanceof Error ? error.message : 'Couldn’t save that. Try again.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <section className="help-section help-pin">
        <div className="help-row-actions">
          {pinned ? (
            <button
              type="button"
              className="link-button"
              disabled={busy}
              onClick={() =>
                void run(() => unpinShop(queryClient, help.ingredientId), 'Unpinned. The list goes by where you buy it.')
              }
            >
              Stop always using {help.suggestion?.shopName}
            </button>
          ) : (
            <button type="button" className="link-button" aria-expanded={choosing} onClick={() => setChoosing((c) => !c)}>
              Always get it at one shop
            </button>
          )}
        </div>
        {choosing && (
          <div role="group" aria-label={`Always get ${help.name} at`} className="help-shops">
            {(shops.data ?? []).map((shop) => (
              <button
                key={shop.id}
                type="button"
                className="help-shop"
                disabled={busy}
                onClick={() =>
                  void run(
                    () => pinShop(queryClient, help.ingredientId, shop.id),
                    `Pinned. ${capitalise(help.name)} will always go under ${shop.name}.`,
                  )
                }
              >
                {shop.name}
              </button>
            ))}
          </div>
        )}
      </section>
    </>
  );
}

function SwapBlock({
  swap,
  help,
  recipe,
  onClose,
}: {
  swap: Swap;
  help: Help;
  recipe?: Props['recipe'];
  onClose: () => void;
}) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [busy, setBusy] = useState(false);

  async function use() {
    if (!recipe) return;
    setBusy(true);
    try {
      if (swap.active) {
        await endSwap(queryClient, recipe.id, help.ingredientId);
        toast(`Back to ${help.name}.`);
      } else {
        await chooseSwap(queryClient, recipe.id, help.ingredientId, swap.id);
        toast('Swapped for this time. The recipe itself hasn’t changed.');
      }
      onClose();
    } catch (error) {
      setBusy(false);
      toast(error instanceof Error ? error.message : 'Couldn’t change that. Try again.');
    }
  }

  return (
    <div className="help-swap">
      <b className="help-swap-name">{swap.name}</b>
      {swap.worked && <span className="help-swap-note">Worked for you before</span>}
      {swap.needs.length > 0 && <span className="help-swap-note">You’d need {andList(swap.needs)}</span>}
      {swap.origin === 'ai' && <span className="help-swap-note">AI suggestion, not checked</span>}
      <span>{swap.how}</span>
      {swap.effect && <span className="muted">{swap.effect}</span>}
      {swap.allergen && <b>{swap.allergen}</b>}
      {recipe && (
        <div className="help-swap-action">
          <button type="button" className="button button-secondary" disabled={busy} onClick={() => void use()}>
            {swap.active ? `Go back to ${help.name}` : 'Use this instead'}
          </button>
        </div>
      )}
    </div>
  );
}

/**
 * "Same as another ingredient": the one that goes becomes another name for the one kept, and its recipes,
 * list, purchases and cupboard move across. Built-in ingredients can only be kept. Not drawn in the prototype.
 */
function SameAs({ help, onClose }: { help: Help; onClose: () => void }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [open, setOpen] = useState(false);
  const [text, setText] = useState('');
  const [found, setFound] = useState<IngredientMatch[] | null>(null);
  const [busy, setBusy] = useState(false);

  // From a built-in one, only your own can join it; yours can join anything.
  const candidates = (found ?? []).filter((m) => m.id !== help.ingredientId && (!help.builtIn || !m.builtIn));

  async function search(e: FormEvent) {
    e.preventDefault();
    if (!text.trim()) return;
    try {
      setFound(await searchIngredients(text.trim()));
    } catch (error) {
      toast(error instanceof Error ? error.message : 'Couldn’t search. Try again.');
    }
  }

  async function merge(other: IngredientMatch) {
    setBusy(true);
    try {
      const kept = help.builtIn
        ? await mergeIngredient(queryClient, other.id, help.ingredientId)
        : await mergeIngredient(queryClient, help.ingredientId, other.id);
      toast(`Done. “${help.builtIn ? other.name : help.name}” is now another name for ${kept.name}.`);
      onClose();
    } catch (error) {
      setBusy(false);
      toast(error instanceof Error ? error.message : 'Couldn’t join them. Try again.');
    }
  }

  return (
    <section className="help-section help-same">
      <button type="button" className="link-button" aria-expanded={open} onClick={() => setOpen((o) => !o)}>
        Same as another ingredient
      </button>
      {open && (
        <>
          <p className="help-small">
            Joins them into one, so the list, cupboard and shops treat them as the same thing. Recipes keep their own wording.
          </p>
          <form className="inline-form" onSubmit={(e) => void search(e)}>
            <input
              className="input"
              aria-label="Which ingredient is it the same as?"
              placeholder="Which ingredient?"
              value={text}
              onChange={(e) => setText(e.target.value)}
            />
            <button type="submit" className="button button-secondary">
              Find
            </button>
          </form>
          {found && candidates.length === 0 && <p className="help-small">Nothing found to join it with.</p>}
          {candidates.length > 0 && (
            <ul className="help-matches">
              {candidates.map((m) => (
                <li key={m.id}>
                  <span>{capitalise(m.name)}</span>
                  <button
                    type="button"
                    className="link-button"
                    disabled={busy}
                    aria-label={`${capitalise(help.name)} is the same as ${m.name}`}
                    onClick={() => void merge(m)}
                  >
                    Same thing
                  </button>
                </li>
              ))}
            </ul>
          )}
        </>
      )}
    </section>
  );
}

