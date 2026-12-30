import { useState, type FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Icon } from '../../app/icons';
import { useToast } from '../../components/toast';
import { addToCupboard, capitalise, runOut, setAlwaysHave, useCupboard, type CupboardItem } from '../shopping/api';
import '../shopping/ListPage.css';
import './CupboardPage.css';

export function CupboardPage() {
  const cupboard = useCupboard();

  return (
    <div className="page cupboard">
      <div>
        <h1 className="page-title">Cupboard</h1>
        <p className="muted cupboard-intro">
          Things you usually have in. They stay off your shopping list, and swaps use them first. Mark the ones you
          always keep in.
        </p>
      </div>
      <AddToCupboard />
      {cupboard.isPending ? (
        <>
          <p className="visually-hidden" role="status">
            Loading your cupboard
          </p>
          <ul className="cupboard-items" aria-hidden="true">
            {Array.from({ length: 8 }, (_, i) => (
              <li key={i} className="cupboard-item">
                <span className="skeleton skeleton-line" style={{ width: `${40 + ((i * 17) % 40)}%` }} />
              </li>
            ))}
          </ul>
        </>
      ) : cupboard.isError ? (
        <div className="list-problem">
          <p role="alert">{cupboard.error.message}</p>
          <button type="button" className="button button-secondary" onClick={() => void cupboard.refetch()}>
            Try again
          </button>
        </div>
      ) : cupboard.data.length === 0 ? (
        <p className="cupboard-empty">
          Nothing here yet. Add what you keep in, such as rice, oil or spices, and recipes will leave them off your
          list.
        </p>
      ) : (
        <ul className="cupboard-items" aria-label="In your cupboard">
          {cupboard.data.map((item) => (
            <CupboardRow key={item.ingredientId} item={item} />
          ))}
        </ul>
      )}
    </div>
  );
}

function AddToCupboard() {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!text.trim()) return;
    setBusy(true);
    try {
      await addToCupboard(queryClient, text.trim());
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
        aria-label="Add to cupboard"
        placeholder="Add to cupboard"
        value={text}
        onChange={(e) => setText(e.target.value)}
      />
      <button type="submit" className="button button-primary" disabled={busy}>
        Add
      </button>
    </form>
  );
}

function CupboardRow({ item }: { item: CupboardItem }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [busy, setBusy] = useState(false);
  const name = capitalise(item.name);

  async function run(action: () => Promise<unknown>, done?: string) {
    setBusy(true);
    try {
      await action();
      if (done) toast(done);
    } catch (error) {
      toast(error instanceof Error ? error.message : 'Couldn’t save that. Try again.');
      setBusy(false);
    }
    // On success a row that ran out is gone, so there's nothing to re-enable.
    if (!done) setBusy(false);
  }

  return (
    <li className="cupboard-item">
      <span className="cupboard-name">
        {name}
        {item.alwaysHave && <span className="cupboard-sub">Always have</span>}
      </span>
      <button
        type="button"
        className="cupboard-always"
        aria-pressed={item.alwaysHave}
        aria-label={`Always have ${item.name}`}
        disabled={busy}
        onClick={() => void run(() => setAlwaysHave(queryClient, item.ingredientId, !item.alwaysHave))}
      >
        <Icon name="bookmark" size={22} filled={item.alwaysHave} />
      </button>
      <button
        type="button"
        className="link-button cupboard-out"
        aria-label={`Run out of ${item.name}`}
        disabled={busy}
        onClick={() => void run(() => runOut(queryClient, item.ingredientId), `${name} moved to your shopping list.`)}
      >
        Run out
      </button>
    </li>
  );
}
