import { useState, type FormEvent } from 'react';
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import { Field, FormError } from '../../components/forms';
import { AuthLayout } from './AuthLayout';
import { safeNext, signUp, useMe } from './session';
import { useFormErrors } from './useFormErrors';

export function SignUpPage() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const next = safeNext(params.get('next'));
  const me = useMe();
  const errors = useFormErrors();
  const [displayName, setDisplayName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);

  if (me.data) return <Navigate to={next} replace />;

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    errors.clear();
    setBusy(true);
    try {
      await signUp(queryClient, { email, password, displayName: displayName || undefined });
      navigate(next, { replace: true });
    } catch (e) {
      errors.show(e);
      errors.focusFirst(form);
      setBusy(false);
    }
  }

  const signInLink = next === '/' ? '/signin' : `/signin?next=${encodeURIComponent(next)}`;
  return (
    <AuthLayout title="Create an account" onSubmit={submit}>
      <FormError message={errors.form} />
      <Field
        label="Your name"
        hint="Optional."
        autoComplete="name"
        value={displayName}
        onChange={(e) => setDisplayName(e.target.value)}
        error={errors.fields.displayName}
      />
      <Field
        label="Email"
        type="email"
        autoComplete="email"
        value={email}
        onChange={(e) => setEmail(e.target.value)}
        error={errors.fields.email}
      />
      <Field
        label="Password"
        type="password"
        autoComplete="new-password"
        hint="At least 12 characters. A few words together works well."
        value={password}
        onChange={(e) => setPassword(e.target.value)}
        error={errors.fields.password}
      />
      <button type="submit" className="button button-primary" disabled={busy}>
        Create account
      </button>
      <div className="auth-links">
        <p>
          Already have an account?{' '}
          <Link to={signInLink} className="link-button">
            Sign in
          </Link>
        </p>
      </div>
    </AuthLayout>
  );
}
