import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { fakeApi, signedIn, signedOut } from '../../test/fakeApi';
import { renderApp } from '../../test/render';
import { safeNext } from './session';

describe('signing in', () => {
  it('sends someone who is signed out to sign in, then back where they were', async () => {
    document.cookie = 'XSRF-TOKEN=abc123; path=/';
    const calls = fakeApi({
      ...signedOut,
      'POST /api/auth/login': { status: 200, body: { email: 'steve@example.com' } },
    });
    const { router } = renderApp('/cupboard');

    await screen.findByRole('heading', { name: 'Sign in to your recipes' });
    expect(router.state.location.search).toBe('?next=%2Fcupboard');

    await userEvent.type(screen.getByLabelText('Email'), 'steve@example.com');
    await userEvent.type(screen.getByLabelText('Password'), 'correct horse battery');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));

    await screen.findByRole('heading', { level: 1, name: 'Cupboard' });
    const login = calls.find((c) => c.key === 'POST /api/auth/login')!;
    expect(login.body).toEqual({ email: 'steve@example.com', password: 'correct horse battery' });
    expect(login.headers['X-XSRF-TOKEN']).toBe('abc123');
  });

  it('shows the server’s message when the password is wrong', async () => {
    document.cookie = 'XSRF-TOKEN=abc123; path=/';
    fakeApi({
      ...signedOut,
      'POST /api/auth/login': { status: 401, body: { detail: 'That email and password don’t match. Try again.' } },
    });
    renderApp('/signin');
    await userEvent.type(await screen.findByLabelText('Email'), 'steve@example.com');
    await userEvent.type(screen.getByLabelText('Password'), 'nope');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('That email and password don’t match.');
  });

  it('shows field errors beside their fields and focuses the first', async () => {
    document.cookie = 'XSRF-TOKEN=abc123; path=/';
    fakeApi({
      ...signedOut,
      'POST /api/auth/signup': {
        status: 400,
        body: { detail: 'Check the highlighted fields.', errors: { password: 'Use at least 12 characters.' } },
      },
    });
    renderApp('/signup');
    await userEvent.type(await screen.findByLabelText('Email'), 'steve@example.com');
    await userEvent.type(screen.getByLabelText('Password'), 'short');
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));

    const password = screen.getByLabelText('Password');
    await waitFor(() => expect(password).toHaveAttribute('aria-invalid', 'true'));
    expect(password).toHaveAccessibleDescription(expect.stringContaining('Use at least 12 characters.'));
    await waitFor(() => expect(password).toHaveFocus());
  });

  it('fetches a CSRF token first if the cookie has gone', async () => {
    const calls = fakeApi({
      ...signedOut,
      'GET /api/health': () => {
        document.cookie = 'XSRF-TOKEN=fresh; path=/';
        return { status: 200, body: { status: 'UP' } };
      },
      'POST /api/auth/login': { status: 200, body: { email: 'steve@example.com' } },
    });
    renderApp('/signin');
    await userEvent.type(await screen.findByLabelText('Email'), 'steve@example.com');
    await userEvent.type(screen.getByLabelText('Password'), 'correct horse battery');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    await waitFor(() => expect(calls.some((c) => c.key === 'POST /api/auth/login')).toBe(true));
    expect(calls.find((c) => c.key === 'POST /api/auth/login')!.headers['X-XSRF-TOKEN']).toBe('fresh');
  });

  it('a signed-in user going to sign in is sent into the app', async () => {
    fakeApi(signedIn);
    const { router } = renderApp('/signin');
    await waitFor(() => expect(router.state.location.pathname).toBe('/'));
  });

  it('only goes back to paths inside the app', () => {
    expect(safeNext('/list')).toBe('/list');
    expect(safeNext('//evil.example')).toBe('/');
    expect(safeNext('/\\evil.example')).toBe('/');
    expect(safeNext('https://evil.example')).toBe('/');
    expect(safeNext(null)).toBe('/');
  });
});

describe('settings', () => {
  it('changes the password and says so', async () => {
    document.cookie = 'XSRF-TOKEN=abc123; path=/';
    const calls = fakeApi({ ...signedIn, 'PUT /api/me/password': { status: 204 } });
    renderApp('/settings');
    await userEvent.click(await screen.findByRole('button', { name: 'Change password' }));
    await userEvent.type(screen.getByLabelText('Current password'), 'correct horse battery');
    await userEvent.type(screen.getByLabelText('New password'), 'a brand new password');
    await userEvent.click(screen.getByRole('button', { name: 'Save new password' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Password changed.');
    expect(calls.find((c) => c.key === 'PUT /api/me/password')!.body).toEqual({
      currentPassword: 'correct horse battery',
      newPassword: 'a brand new password',
    });
    await waitFor(() => expect(screen.getByRole('button', { name: 'Change password' })).toHaveFocus());
  });

  it('signs out and goes to sign in', async () => {
    document.cookie = 'XSRF-TOKEN=abc123; path=/';
    fakeApi({ ...signedIn, 'POST /api/auth/logout': { status: 204 } });
    const { router } = renderApp('/settings');
    await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/signin'));
    expect(await screen.findByRole('heading', { name: 'Sign in to your recipes' })).toBeInTheDocument();
  });
});
