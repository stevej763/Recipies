import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { fakeApi, locked, noPinYet, unlocked } from '../../test/fakeApi';
import { renderApp } from '../../test/render';
import { api } from '../../api/client';
import type { IngredientLine, Recipe, RecipeSummary } from '../recipe/api';
import { fullPath, safeNext, viewPath } from './session';

const line = (text: string, extra: Partial<IngredientLine> = {}): IngredientLine => ({
  id: text,
  text,
  optional: false,
  needsCheck: false,
  inCupboard: false,
  inGuide: false,
  ...extra,
});

const dal: Recipe = {
  id: 'dal',
  title: 'Tarka dal',
  servings: 4,
  version: 1,
  tags: [],
  timesMade: 1,
  lastMadeOn: '2026-12-01',
  cooks: [{ id: 'cook-1', cookedOn: '2026-12-01', photos: [], swaps: [], nextTimeNote: 'More garlic' }],
  coverPicked: false,
  toBuy: 2,
  onList: false,
  ingredients: [line('250g red lentils', { quantity: 250, unit: 'g', name: 'red lentils', inGuide: true })],
  steps: ['Rinse the lentils.', 'Simmer for 25 minutes.'],
};

const summary: RecipeSummary = { id: 'dal', title: 'Tarka dal', tags: [], toBuy: 2, timesMade: 1, onList: false };

describe('the start screen', () => {
  it('sends a locked browser there, then back where it was after the PIN', async () => {
    document.cookie = 'XSRF-TOKEN=abc123; path=/';
    let isUnlocked = false;
    const calls = fakeApi({
      'GET /api/session': () => ({ status: 200, body: { pinChosen: true, unlocked: isUnlocked } }),
      'POST /api/session/unlock': () => {
        isUnlocked = true;
        return { status: 200, body: { pinChosen: true, unlocked: true } };
      },
      'GET /api/cupboard': { status: 200, body: [] },
      'GET /api/list': { status: 200, body: { items: [], batches: [] } },
      'GET /api/shops': { status: 200, body: [] },
    });
    const { router } = renderApp('/cupboard');

    await screen.findByRole('heading', { name: 'Recipes' });
    expect(router.state.location.pathname).toBe('/start');
    expect(router.state.location.search).toBe('?next=%2Fcupboard');

    const pin = screen.getByLabelText('PIN');
    expect(pin).toHaveAttribute('inputmode', 'numeric');
    await userEvent.type(pin, '2468');
    await userEvent.click(screen.getByRole('button', { name: 'Unlock' }));

    await screen.findByRole('heading', { level: 1, name: 'Cupboard' });
    const sent = calls.find((c) => c.key === 'POST /api/session/unlock')!;
    expect(sent.body).toEqual({ pin: '2468' });
    expect(sent.headers['X-XSRF-TOKEN']).toBe('abc123');
  });

  it('shows the server’s message for a wrong PIN and empties the box', async () => {
    document.cookie = 'XSRF-TOKEN=abc123; path=/';
    fakeApi({
      ...locked,
      'POST /api/session/unlock': { status: 401, body: { detail: 'That PIN isn’t right. Try again.' } },
    });
    renderApp('/start');
    await userEvent.type(await screen.findByLabelText('PIN'), '0000');
    await userEvent.click(screen.getByRole('button', { name: 'Unlock' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('That PIN isn’t right. Try again.');
    expect(screen.getByLabelText('PIN')).toHaveValue('');
  });

  it('asks for a PIN twice the first time, and says when they differ', async () => {
    document.cookie = 'XSRF-TOKEN=abc123; path=/';
    const calls = fakeApi({
      ...noPinYet,
      'POST /api/session/pin': { status: 200, body: { pinChosen: true, unlocked: true } },
      'GET /api/recipes': { status: 200, body: [] },
    });
    const { router } = renderApp('/start');
    await screen.findByRole('heading', { name: 'Choose a PIN' });

    await userEvent.type(screen.getByLabelText('PIN'), '1357');
    await userEvent.type(screen.getByLabelText('PIN again'), '1358');
    await userEvent.click(screen.getByRole('button', { name: 'Save PIN' }));
    const again = screen.getByLabelText('PIN again');
    await waitFor(() => expect(again).toHaveAttribute('aria-invalid', 'true'));
    expect(again).toHaveAccessibleDescription('The two PINs don’t match.');
    expect(calls.some((c) => c.key === 'POST /api/session/pin')).toBe(false);

    await userEvent.clear(again);
    await userEvent.type(again, '1357');
    await userEvent.click(screen.getByRole('button', { name: 'Save PIN' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/'));
    expect(calls.find((c) => c.key === 'POST /api/session/pin')!.body).toEqual({ pin: '1357' });
  });

  it('shows the PIN rule beside the field', async () => {
    document.cookie = 'XSRF-TOKEN=abc123; path=/';
    fakeApi({
      ...noPinYet,
      'POST /api/session/pin': {
        status: 400,
        body: { detail: 'Check the highlighted fields.', errors: { pin: 'Use 4 to 8 numbers.' } },
      },
    });
    renderApp('/start');
    await userEvent.type(await screen.findByLabelText('PIN'), '12');
    await userEvent.type(screen.getByLabelText('PIN again'), '12');
    await userEvent.click(screen.getByRole('button', { name: 'Save PIN' }));
    const pin = screen.getByLabelText('PIN');
    await waitFor(() => expect(pin).toHaveAttribute('aria-invalid', 'true'));
    expect(pin).toHaveAccessibleDescription(expect.stringContaining('Use 4 to 8 numbers.'));
    await waitFor(() => expect(pin).toHaveFocus());
  });

  it('sends an unlocked browser straight into the app', async () => {
    fakeApi({ ...unlocked, 'GET /api/recipes': { status: 200, body: [] }, 'GET /api/list': { status: 200, body: { items: [], batches: [] } } });
    const { router } = renderApp('/start?next=%2F');
    await waitFor(() => expect(router.state.location.pathname).toBe('/'));
  });

  it('goes back to the start screen when a change is refused because this browser was locked elsewhere', async () => {
    document.cookie = 'XSRF-TOKEN=abc123; path=/';
    let isUnlocked = true;
    fakeApi({
      'GET /api/session': () => ({ status: 200, body: { pinChosen: true, unlocked: isUnlocked } }),
      'GET /api/list': { status: 200, body: { items: [], batches: [] } },
      'GET /api/shops': { status: 200, body: [] },
      'GET /api/cupboard': { status: 200, body: [] },
      'POST /api/cupboard': () => {
        isUnlocked = false;
        return { status: 401, body: { detail: 'Enter the PIN to make changes.' } };
      },
    });
    const { router } = renderApp('/cupboard');
    await screen.findByRole('heading', { level: 1, name: 'Cupboard' });
    // Any change refused with 401, as when another device changed the PIN.
    await act(() => api('POST', '/api/cupboard', { name: 'rice' }).catch(() => undefined));
    await waitFor(() => expect(router.state.location.pathname).toBe('/start'));
    expect(router.state.location.search).toBe('?next=%2Fcupboard');
  });
});

describe('the read-only view', () => {
  it('is offered on the start screen and opens the recipe that was asked for', async () => {
    fakeApi({ ...locked, 'GET /api/recipes/dal': { status: 200, body: dal } });
    const { router } = renderApp('/recipes/dal');
    await userEvent.click(await screen.findByRole('link', { name: 'Just view recipes' }));
    await screen.findByRole('heading', { level: 1, name: 'Tarka dal' });
    expect(router.state.location.pathname).toBe('/view/recipes/dal');
  });

  it('lists recipes with nothing to add or change', async () => {
    fakeApi({ ...locked, 'GET /api/recipes': { status: 200, body: [summary] } });
    renderApp('/view');
    const card = await screen.findByRole('link', { name: /Tarka dal/ });
    expect(card).toHaveAttribute('href', '/view/recipes/dal');
    expect(screen.queryByRole('link', { name: 'Add a recipe' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /to shopping list/ })).not.toBeInTheDocument();
    expect(screen.queryByText('Buy 2 things')).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Enter PIN' })).toHaveAttribute('href', '/start');
  });

  it('shows a recipe without editing, the list, cooks or help, but can cook from it', async () => {
    fakeApi({ ...locked, 'GET /api/recipes/dal': { status: 200, body: dal } });
    renderApp('/view/recipes/dal');
    await screen.findByRole('heading', { level: 1, name: 'Tarka dal' });

    for (const name of ['Edit', 'I made this', 'Find or swap']) {
      expect(screen.queryByRole('button', { name })).not.toBeInTheDocument();
      expect(screen.queryByRole('link', { name })).not.toBeInTheDocument();
    }
    expect(screen.queryByRole('button', { name: /to list/ })).not.toBeInTheDocument();
    expect(screen.getByText('red lentils')).toBeInTheDocument();
    expect(screen.getByText('More garlic')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Add photo/ })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'All recipes' })).toHaveAttribute('href', '/view');
    expect(screen.getByRole('link', { name: 'Start cooking' })).toHaveAttribute('href', '/view/recipes/dal/cook?serves=4');
    expect(screen.getByRole('link', { name: 'Enter PIN' })).toHaveAttribute('href', '/start?next=%2Frecipes%2Fdal');
  });

  it('finishes cooking without saving anything', async () => {
    const calls = fakeApi({ ...locked, 'GET /api/recipes/dal': { status: 200, body: dal } });
    const { router } = renderApp('/view/recipes/dal/cook');
    await userEvent.click(await screen.findByRole('button', { name: 'Next step' }));
    await userEvent.click(screen.getByRole('button', { name: 'Finish' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/view/recipes/dal'));
    expect(calls.some((c) => c.key.startsWith('POST'))).toBe(false);
  });

  it('maps paths between the full app and the read-only view', () => {
    expect(viewPath('/recipes/dal')).toBe('/view/recipes/dal');
    expect(viewPath('/recipes/dal/cook?serves=2')).toBe('/view/recipes/dal/cook?serves=2');
    expect(viewPath('/recipes/dal/edit')).toBe('/view');
    expect(viewPath('/recipes/new')).toBe('/view');
    expect(viewPath('/list')).toBe('/view');
    expect(fullPath('/view')).toBe('/');
    expect(fullPath('/view?q=dal')).toBe('/?q=dal');
    expect(fullPath('/view/recipes/dal')).toBe('/recipes/dal');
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
  it('changes the PIN and says so', async () => {
    document.cookie = 'XSRF-TOKEN=abc123; path=/';
    const calls = fakeApi({ ...unlocked, 'PUT /api/session/pin': { status: 204 }, 'GET /api/shops': { status: 200, body: [] }, 'GET /api/list': { status: 200, body: { items: [], batches: [] } } });
    renderApp('/settings');
    await userEvent.click(await screen.findByRole('button', { name: 'Change PIN' }));
    await userEvent.type(screen.getByLabelText('Current PIN'), '2468');
    await userEvent.type(screen.getByLabelText('New PIN'), '1357');
    await userEvent.click(screen.getByRole('button', { name: 'Save new PIN' }));

    expect(await screen.findByText(/^PIN changed\./)).toBeInTheDocument();
    expect(calls.find((c) => c.key === 'PUT /api/session/pin')!.body).toEqual({ currentPin: '2468', newPin: '1357' });
    await waitFor(() => expect(screen.getByRole('button', { name: 'Change PIN' })).toHaveFocus());
  });

  it('locks this device and goes to the start screen', async () => {
    document.cookie = 'XSRF-TOKEN=abc123; path=/';
    fakeApi({ ...unlocked, 'POST /api/session/lock': { status: 204 }, 'GET /api/shops': { status: 200, body: [] }, 'GET /api/list': { status: 200, body: { items: [], batches: [] } } });
    const { router } = renderApp('/settings');
    await userEvent.click(await screen.findByRole('button', { name: 'Lock this device' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/start'));
    expect(await screen.findByLabelText('PIN')).toBeInTheDocument();
  });
});
