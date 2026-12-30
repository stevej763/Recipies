import { useState, type ReactNode } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router';
import { Icon } from '../../app/icons';
import { ApiError } from '../../api/client';
import { Dialog } from '../../components/dialog';
import { useToast } from '../../components/toast';
import { addRecipe, andList, changeBatch, lineText, plural, previewRecipe, type Preview } from './api';
import './AddToList.css';

type Target = { id: string; title: string; servings?: number };

type Open =
  | { kind: 'again'; recipe: Target }
  | { kind: 'choose'; recipe: Target; batchId?: string; anotherBatch?: boolean };

/**
 * “Add to list” in one tap. It adds everything not in the cupboard, then says what it skipped, with
 * Change to tick or untick lines. A recipe already on the list asks first about a second batch.
 * Render `dialogs` once on the page that uses it.
 */
export function useAddToList(): { add: (recipe: Target, onList: boolean, toBuy: number) => void; dialogs: ReactNode } {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [open, setOpen] = useState<Open | null>(null);

  async function addNow(recipe: Target, anotherBatch: boolean) {
    try {
      const result = await addRecipe(queryClient, { recipeId: recipe.id, servings: recipe.servings, anotherBatch });
      const skipped = result.skipped.length ? ` Skipped ${andList(result.skipped)}, already in your cupboard.` : '';
      toast(`${plural(result.added, 'thing')} added.${skipped}`, {
        action: { label: 'Change', run: () => setOpen({ kind: 'choose', recipe, batchId: result.batchId }) },
      });
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        setOpen({ kind: 'again', recipe });
        return;
      }
      toast(error instanceof Error ? error.message : 'Couldn’t add it. Try again.');
    }
  }

  function add(recipe: Target, onList: boolean, toBuy: number) {
    if (onList) {
      setOpen({ kind: 'again', recipe });
    } else if (toBuy === 0) {
      toast('Everything’s in your cupboard, so nothing was added.', {
        action: { label: 'Change', run: () => setOpen({ kind: 'choose', recipe }) },
      });
    } else {
      void addNow(recipe, false);
    }
  }

  const close = () => setOpen(null);
  const dialogs =
    open?.kind === 'again' ? (
      <AlreadyOnList
        title={open.recipe.title}
        onClose={close}
        onAnother={() => {
          close();
          void addNow(open.recipe, true);
        }}
      />
    ) : open?.kind === 'choose' ? (
      <WhatToBuy recipe={open.recipe} batchId={open.batchId} anotherBatch={open.anotherBatch} onClose={close} />
    ) : null;

  return { add, dialogs };
}

/** Not in the prototype: the plan asks whether to add another batch when a recipe is already on the list. */
function AlreadyOnList({ title, onClose, onAnother }: { title: string; onClose: () => void; onAnother: () => void }) {
  const navigate = useNavigate();
  return (
    <Dialog title="Already on your list" onClose={onClose}>
      <p>{title} is already on your list. Add another batch, for twice as much, or leave it as it is.</p>
      <div className="dialog-actions">
        <button type="button" className="button button-primary" onClick={onAnother}>
          Add another batch
        </button>
        <button type="button" className="button button-secondary" onClick={() => void navigate('/list')}>
          View list
        </button>
      </div>
    </Dialog>
  );
}

/** Every line of the recipe, ticked if it is (or will be) on the list. Done saves the choice. */
function WhatToBuy({
  recipe,
  batchId,
  anotherBatch,
  onClose,
}: {
  recipe: Target;
  batchId?: string;
  anotherBatch?: boolean;
  onClose: () => void;
}) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const query = useQuery({
    queryKey: ['list-preview', recipe.id, recipe.servings ?? null, batchId ?? null],
    queryFn: () => previewRecipe(recipe.id, recipe.servings, batchId),
    gcTime: 0,
  });
  const preview: Preview | undefined = query.data;
  // Until the first tap, the ticks are the server's: what's on the list, or what one tap adds.
  const [picked, setPicked] = useState<Set<string> | null>(null);
  const chosen = picked ?? new Set((preview?.lines ?? []).filter((l) => l.chosen).map((l) => l.lineId));
  const [saveProblem, setSaveProblem] = useState<string>();
  const problem = saveProblem ?? (query.isError ? query.error.message : undefined);
  const [busy, setBusy] = useState(false);

  function flip(lineId: string) {
    const next = new Set(chosen);
    if (next.has(lineId)) next.delete(lineId);
    else next.add(lineId);
    setPicked(next);
  }

  async function done() {
    if (!preview) return onClose();
    const lineIds = preview.lines.filter((l) => chosen.has(l.lineId)).map((l) => l.lineId);
    setBusy(true);
    try {
      if (batchId) {
        await changeBatch(queryClient, batchId, lineIds);
        toast('List updated.');
      } else if (lineIds.length > 0) {
        const result = await addRecipe(queryClient, {
          recipeId: recipe.id,
          servings: recipe.servings,
          lineIds,
          anotherBatch: anotherBatch ?? preview.onList,
        });
        toast(`${plural(result.added, 'thing')} added.`);
      }
      onClose();
    } catch (error) {
      setSaveProblem(error instanceof Error ? error.message : 'Couldn’t save. Try again.');
      setBusy(false);
    }
  }

  return (
    <Dialog title="What to buy" onClose={onClose}>
      {problem && (
        <p role="alert" className="form-error">
          {problem}
        </p>
      )}
      {!preview && !problem && (
        <p className="muted" role="status">
          Loading
        </p>
      )}
      {preview && (
        <ul className="what-to-buy" aria-label={`Ingredients for ${preview.title}`}>
          {preview.lines.map((line) => {
            const on = chosen.has(line.lineId);
            const sub = line.inCupboard ? 'In your cupboard' : line.optional ? 'Optional' : '';
            return (
              <li key={line.lineId}>
                <button type="button" role="checkbox" aria-checked={on} className="tick-row" onClick={() => flip(line.lineId)}>
                  <span className="tick-box">
                    <Icon name="tick" size={18} />
                  </span>
                  <span className="what-to-buy-text">{lineText(line)}</span>
                  {sub && <span className="what-to-buy-sub">{sub}</span>}
                </button>
              </li>
            );
          })}
        </ul>
      )}
      <button type="button" className="button button-primary" disabled={busy} onClick={() => void done()}>
        Done
      </button>
    </Dialog>
  );
}
