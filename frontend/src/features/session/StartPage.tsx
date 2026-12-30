import { useState, type FormEvent } from 'react';
import { Link, Navigate, useLocation, useNavigate, useSearchParams } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import plainPlate from '../../assets/plain-plate.svg';
import { Field, FormError } from '../../components/forms';
import { useFormErrors } from '../../components/useFormErrors';
import { choosePin, JUST_LOCKED, safeNext, unlock, useSession, viewPath } from './session';
import './StartPage.css';

/** The PIN keyboard on phones. */
const pinInput = { type: 'password', inputMode: 'numeric', pattern: '[0-9]*', maxLength: 8 } as const;

/**
 * Where the app opens when this browser isn't unlocked: enter the PIN (or choose one, the first time), or just
 * view the recipes.
 */
export function StartPage() {
  const [params] = useSearchParams();
  const next = safeNext(params.get('next'));
  const session = useSession();
  const justLocked = (useLocation().state as typeof JUST_LOCKED | null)?.justLocked === true;

  if (session.isPending) return null; // usually a few milliseconds; the design asks for no spinner under a second
  if (session.data?.unlocked && !justLocked) return <Navigate to={next} replace />;

  return (
    <main className="start-page">
      <div className="start-panel">
        <img className="start-picture" src={plainPlate} alt="" />
        {session.isError ? (
          <>
            <h1 className="start-title">Recipes</h1>
            <p role="alert" className="form-error">
              {session.error.message}
            </p>
            <button type="button" className="button button-primary" onClick={() => void session.refetch()}>
              Try again
            </button>
          </>
        ) : session.data.pinChosen ? (
          <UnlockForm next={next} />
        ) : (
          <ChoosePinForm next={next} />
        )}
        <div className="start-view">
          <p className="muted">Just want to cook from a recipe? You can view them all without the PIN.</p>
          <Link to={viewPath(next)} className="button button-secondary">
            Just view recipes
          </Link>
        </div>
      </div>
    </main>
  );
}

function UnlockForm({ next }: { next: string }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const errors = useFormErrors();
  const [pin, setPin] = useState('');
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    errors.clear();
    setBusy(true);
    try {
      await unlock(queryClient, pin);
      navigate(next, { replace: true });
    } catch (e) {
      errors.show(e);
      setPin('');
      errors.focusFirst(form);
      setBusy(false);
    }
  }

  return (
    <form className="start-form" onSubmit={submit} noValidate>
      <h1 className="start-title">Recipes</h1>
      <p className="muted start-lead">Enter the PIN to add recipes, use the shopping list and change things.</p>
      <FormError message={errors.form} />
      <Field
        label="PIN"
        {...pinInput}
        autoComplete="current-password"
        value={pin}
        onChange={(e) => setPin(e.target.value)}
        error={errors.fields.pin}
      />
      <button type="submit" className="button button-primary" disabled={busy}>
        Unlock
      </button>
    </form>
  );
}

function ChoosePinForm({ next }: { next: string }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const errors = useFormErrors();
  const [pin, setPin] = useState('');
  const [again, setAgain] = useState('');
  const [mismatch, setMismatch] = useState(false);
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    errors.clear();
    const differs = pin !== again;
    setMismatch(differs);
    if (differs) {
      errors.focusFirst(form);
      return;
    }
    setBusy(true);
    try {
      await choosePin(queryClient, pin);
      navigate(next, { replace: true });
    } catch (e) {
      errors.show(e);
      errors.focusFirst(form);
      setBusy(false);
    }
  }

  return (
    <form className="start-form" onSubmit={submit} noValidate>
      <h1 className="start-title">Choose a PIN</h1>
      <p className="muted start-lead">
        You’ll need it to add recipes, use the shopping list and change things. Anyone here can view the recipes
        without it.
      </p>
      <FormError message={errors.form} />
      <Field
        label="PIN"
        hint="4 to 8 numbers."
        {...pinInput}
        autoComplete="new-password"
        value={pin}
        onChange={(e) => setPin(e.target.value)}
        error={errors.fields.pin}
      />
      <Field
        label="PIN again"
        {...pinInput}
        autoComplete="new-password"
        value={again}
        onChange={(e) => setAgain(e.target.value)}
        error={mismatch ? 'The two PINs don’t match.' : undefined}
      />
      <button type="submit" className="button button-primary" disabled={busy}>
        Save PIN
      </button>
    </form>
  );
}
