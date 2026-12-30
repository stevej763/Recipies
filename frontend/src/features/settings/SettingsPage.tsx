import { useRef, useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import { Dialog } from '../../components/dialog';
import { Field, FormError } from '../../components/forms';
import { sendWaiting, waitingCount } from '../shopping/sync';
import { changePassword, signOut, useMe } from '../auth/session';
import { useFormErrors } from '../auth/useFormErrors';
import { YourShops } from './YourShops';
import './SettingsPage.css';

export function SettingsPage() {
  const me = useMe();
  return (
    <div className="settings">
      <h1 className="page-title">Settings</h1>
      <YourShops />
      <section className="settings-section" aria-labelledby="account-title">
        <h2 id="account-title" className="section-title">
          Account
        </h2>
        {me.data && <p className="muted settings-status">Signed in as {me.data.email}</p>}
        <ChangePassword />
        <SignOutButton />
      </section>
    </div>
  );
}

function ChangePassword() {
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
      await changePassword({ currentPassword: current, newPassword: next });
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
        {done && 'Password changed. Any other phone or computer you use will need to sign in again.'}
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
          Change password
        </button>
      ) : (
        <form className="password-form" onSubmit={submit} noValidate aria-label="Change password">
          <FormError message={errors.form} />
          <Field
            label="Current password"
            type="password"
            autoComplete="current-password"
            autoFocus
            value={current}
            onChange={(e) => setCurrent(e.target.value)}
            error={errors.fields.currentPassword}
          />
          <Field
            label="New password"
            type="password"
            autoComplete="new-password"
            hint="At least 12 characters."
            value={next}
            onChange={(e) => setNext(e.target.value)}
            error={errors.fields.newPassword}
          />
          <div className="button-row">
            <button type="submit" className="button button-primary" disabled={busy}>
              Save new password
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

/** Signing out clears the phone's copy of the list, so it warns first if changes to it haven't been sent. */
function SignOutButton() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [error, setError] = useState<string>();
  const [unsent, setUnsent] = useState(0);

  async function onClick() {
    setError(undefined);
    await sendWaiting(queryClient);
    if (waitingCount() > 0) setUnsent(waitingCount());
    else await signOutNow();
  }

  async function signOutNow() {
    setUnsent(0);
    try {
      await signOut(queryClient);
      navigate('/signin', { replace: true });
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong. Try again.');
    }
  }

  return (
    <>
      <FormError message={error} />
      <button type="button" className="button button-secondary" onClick={onClick}>
        <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"
          strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
          <path d="M14 4h5v16h-5M10 8l-4 4 4 4M6 12h9" />
        </svg>
        Sign out
      </button>
      {unsent > 0 && (
        <Dialog title="Sign out and lose your changes?" onClose={() => setUnsent(0)}>
          <p>
            {unsent === 1 ? '1 change to your list hasn’t been sent' : `${unsent} changes to your list haven’t been sent`}, because
            there’s no signal. Signing out clears them from this phone.
          </p>
          <div className="dialog-actions">
            <button type="button" className="button button-primary" onClick={() => setUnsent(0)}>
              Stay signed in
            </button>
            <button type="button" className="button button-secondary" onClick={() => void signOutNow()}>
              Sign out anyway
            </button>
          </div>
        </Dialog>
      )}
    </>
  );
}
