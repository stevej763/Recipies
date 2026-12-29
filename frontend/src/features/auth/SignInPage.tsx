import { useState, type FormEvent } from 'react';
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import { Field, FormError } from '../../components/forms';
import { AuthLayout } from './AuthLayout';
import { safeNext, signIn, useMe } from './session';
import { useFormErrors } from './useFormErrors';

export function SignInPage() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const next = safeNext(params.get('next'));
  const me = useMe();
  const errors = useFormErrors();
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
      await signIn(queryClient, { email, password });
      navigate(next, { replace: true });
    } catch (e) {
      errors.show(e);
      errors.focusFirst(form);
      setBusy(false);
    }
  }

  const signUpLink = next === '/' ? '/signup' : `/signup?next=${encodeURIComponent(next)}`;
  return (
    <AuthLayout title="Sign in to your recipes" onSubmit={submit}>
      <FormError message={errors.form} />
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
        autoComplete="current-password"
        value={password}
        onChange={(e) => setPassword(e.target.value)}
        error={errors.fields.password}
      />
      <button type="submit" className="button button-primary" disabled={busy}>
        Sign in
      </button>
      <div className="auth-links">
        <Link to={signUpLink} className="link-button">
          Create an account
        </Link>
      </div>
    </AuthLayout>
  );
}
