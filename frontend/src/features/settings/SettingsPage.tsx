import { useRef, useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import { Field, FormError } from '../../components/forms';
import { useFormErrors } from '../../components/useFormErrors';
import { changePin, JUST_LOCKED, lock } from '../session/session';
import { YourShops } from './YourShops';
import './SettingsPage.css';

export function SettingsPage() {
  return (
    <div className="settings">
      <h1 className="page-title">Settings</h1>
      <YourShops />
      <section className="settings-section" aria-labelledby="pin-title">
        <h2 id="pin-title" className="section-title">
          PIN
        </h2>
        <p className="muted settings-status">
          Anyone can view the recipes. The PIN unlocks adding and changing things, for 30 days on each phone or
          computer.
        </p>
        <ChangePin />
        <LockButton />
      </section>
    </div>
  );
}

/** The PIN keyboard on phones. */
const pinInput = { type: 'password', inputMode: 'numeric', pattern: '[0-9]*', maxLength: 8 } as const;

function ChangePin() {
  const [open, setOpen] = useState(false);
  const [done, setDone] = useState(false);
  const [current, setCurrent] = useState('');
  const [next, setNext] = useState('');
  const [busy, setBusy] = useState(false);
  const errors = useFormErrors();
  const toggle = useRef<HTMLButtonElement>(null);

  function close() {
    setOpen(false);
    setCurrent('');
    setNext('');
    errors.clear();
    requestAnimationFrame(() => toggle.current?.focus());
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    errors.clear();
    setBusy(true);
    try {
      await changePin({ currentPin: current, newPin: next });
      setDone(true);
      close();
    } catch (e) {
      errors.show(e);
      errors.focusFirst(form);
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <div role="status" className="settings-status">
        {done && 'PIN changed. Any other phone or computer will need the new PIN to make changes.'}
      </div>
      {!open ? (
        <button
          ref={toggle}
          type="button"
          className="link-button"
          onClick={() => {
            setDone(false);
            setOpen(true);
          }}
        >
          Change PIN
        </button>
      ) : (
        <form className="password-form" onSubmit={submit} noValidate aria-label="Change PIN">
          <FormError message={errors.form} />
          <Field
            label="Current PIN"
            {...pinInput}
            autoComplete="current-password"
            autoFocus
            value={current}
            onChange={(e) => setCurrent(e.target.value)}
            error={errors.fields.currentPin}
          />
          <Field
            label="New PIN"
            {...pinInput}
            autoComplete="new-password"
            hint="4 to 8 numbers."
            value={next}
            onChange={(e) => setNext(e.target.value)}
            error={errors.fields.newPin}
          />
          <div className="button-row">
            <button type="submit" className="button button-primary" disabled={busy}>
              Save new PIN
            </button>
            <button type="button" className="button button-secondary" onClick={close}>
              Cancel
            </button>
          </div>
        </form>
      )}
    </>
  );
}

/** Locking keeps the phone's copy of the list; changes not yet sent go once it is unlocked again. */
function LockButton() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [error, setError] = useState<string>();

  async function onClick() {
    setError(undefined);
    try {
      await lock(queryClient, () => navigate('/start', { replace: true, state: JUST_LOCKED }));
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong. Try again.');
    }
  }

  return (
    <>
      <FormError message={error} />
      <button type="button" className="button button-secondary" onClick={() => void onClick()}>
        <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"
          strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
          <rect x="5" y="11" width="14" height="10" rx="1" />
          <path d="M8 11V8a4 4 0 0 1 8 0v3" />
        </svg>
        Lock this device
      </button>
    </>
  );
}
