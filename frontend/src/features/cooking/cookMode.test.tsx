import { act, cleanup, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fakeApi, signedIn } from '../../test/fakeApi';
import { renderApp } from '../../test/render';
import type { IngredientLine, Recipe } from '../recipe/api';
import type { Cook } from './api';

const line = (id: string, name: string, extra: Partial<IngredientLine> = {}): IngredientLine => ({
  id,
  text: name,
  name,
  inCupboard: false,
  inGuide: false,
  needsCheck: false,
  optional: false,
  ...extra,
});

const recipe = (extra: Partial<Recipe> = {}): Recipe => ({
  id: 'traybake',
  title: 'Gochujang chicken traybake',
  servings: 4,
  version: 1,
  tags: [],
  ingredients: [
    line('i1', 'gochujang', { quantity: 2, unit: 'tbsp', swap: { name: 'sriracha', substitutionId: 's1' } }),
    line('i2', 'chicken thighs', { quantity: 8 }),
    line('i3', 'sweet potatoes', { quantity: 600, unit: 'g' }),
    line('i4', 'lime', { quantity: 1 }),
  ],
  steps: [
    'Mix the gochujang, soy and honey.',
    'Cut the sweet potatoes into chunks. Toss with the chicken and sauce in a large tray.',
    'Squeeze over the lime and serve.',
  ],
  timesMade: 1,
  lastMadeOn: '2026-12-02',
  cooks: [],
  coverPicked: false,
  toBuy: 0,
  onList: false,
  nextTime: { note: 'Cut the sweet potato smaller.', cookedOn: '2026-12-02' },
  ...extra,
});

const cook = (id: string): Cook => ({ id, cookedOn: '2026-12-29', servings: 6, photos: [], swaps: [] });

function server(current: Recipe = recipe()) {
  return fakeApi({
    ...signedIn,
    'GET /api/recipes/traybake': () => ({ status: 200, body: current }),
    'GET /api/list': { status: 200, body: { items: [], shops: [] } },
  });
}

/** A fake Screen Wake Lock that records what is held. */
function fakeWakeLock() {
  const held: { released: boolean; release: () => Promise<void> }[] = [];
  const request = vi.fn(async () => {
    const lock = {
      released: false,
      release: async () => {
        lock.released = true;
      },
    };
    held.push(lock);
    return lock;
  });
  Object.defineProperty(navigator, 'wakeLock', { value: { request }, configurable: true });
  return { request, held };
}

function setVisibility(state: 'visible' | 'hidden') {
  Object.defineProperty(document, 'visibilityState', { value: state, configurable: true });
  document.dispatchEvent(new Event('visibilitychange'));
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] });
  vi.setSystemTime(new Date(2026, 11, 29, 18, 0));
});

afterEach(() => {
  vi.useRealTimers();
  localStorage.clear();
  Reflect.deleteProperty(navigator, 'wakeLock');
  Reflect.deleteProperty(document, 'visibilityState');
});

describe('Cook mode', () => {
  it('opens from the recipe at its portions and shows each step with its scaled ingredients and the latest note', async () => {
    fakeWakeLock();
    server();
    const { router } = renderApp('/recipes/traybake');
    await userEvent.click(await screen.findByRole('button', { name: 'More portions' }));
    await userEvent.click(screen.getByRole('button', { name: 'More portions' }));
    await userEvent.click(screen.getByRole('link', { name: 'Start cooking' }));

    expect(router.state.location.pathname).toBe('/recipes/traybake/cook');
    expect(router.state.location.search).toBe('?serves=6');
    expect(await screen.findByText('Step 1 of 3')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: 'Mix the gochujang, soy and honey.' })).toBeInTheDocument();
    // The swap chosen for this cook shows in place of what it replaces.
    expect(screen.getByText('sriracha (instead of gochujang)')).toBeInTheDocument();
    const note = screen.getByRole('region', { name: 'Next time' });
    expect(note).toHaveTextContent('Cut the sweet potato smaller.');
    expect(note).toHaveTextContent('From 2 Dec');
    expect(screen.queryByRole('navigation', { name: 'Main' })).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Next step' }));
    expect(screen.getByText('Step 2 of 3')).toBeInTheDocument();
    expect(screen.getByText('12 chicken thighs, 900g sweet potatoes')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Back' }));
    expect(screen.getByText('Step 1 of 3')).toBeInTheDocument();
    // Back on the first step leaves cook mode.
    await userEvent.click(screen.getByRole('button', { name: 'Back' }));
    expect(router.state.location.pathname).toBe('/recipes/traybake');
  });

  it('keeps all the ingredients, scaled, one tap away', async () => {
    fakeWakeLock();
    server();
    renderApp('/recipes/traybake/cook?serves=2');
    await userEvent.click(await screen.findByRole('button', { name: 'Ingredients' }));
    const panel = screen.getByRole('dialog', { name: 'Ingredients' });
    expect(within(panel).getByText('Serves 2')).toBeInTheDocument();
    expect(within(panel).getAllByRole('listitem').map((li) => li.textContent)).toEqual([
      'sriracha (instead of gochujang)',
      '4 chicken thighs',
      '300g sweet potatoes',
      '½ lime',
    ]);
    await userEvent.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Ingredients' })).toHaveFocus();
  });

  it('comes back to the same step after switching apps, even if the phone closed the page', async () => {
    fakeWakeLock();
    server();
    renderApp('/recipes/traybake/cook?serves=4');
    await userEvent.click(await screen.findByRole('button', { name: 'Next step' }));
    expect(screen.getByText('Step 2 of 3')).toBeInTheDocument();

    // The page is thrown away and opened again at the same address.
    cleanup();
    renderApp('/recipes/traybake/cook?serves=4');
    expect(await screen.findByText('Step 2 of 3')).toBeInTheDocument();

    // Leaving cook mode forgets it, so the next cook starts at the beginning.
    await userEvent.click(screen.getByRole('button', { name: 'Leave cook mode' }));
    cleanup();
    renderApp('/recipes/traybake/cook?serves=4');
    expect(await screen.findByText('Step 1 of 3')).toBeInTheDocument();
  });

  it('starts again after a long break', async () => {
    fakeWakeLock();
    server();
    renderApp('/recipes/traybake/cook');
    await userEvent.click(await screen.findByRole('button', { name: 'Next step' }));
    cleanup();
    vi.setSystemTime(new Date(2026, 11, 30, 18, 0));
    renderApp('/recipes/traybake/cook');
    expect(await screen.findByText('Step 1 of 3')).toBeInTheDocument();
  });

  it('“Finish” on the last step logs the cook at these portions and asks how it went', async () => {
    fakeWakeLock();
    let current = recipe();
    const calls = fakeApi({
      ...signedIn,
      'GET /api/list': { status: 200, body: { items: [], shops: [] } },
      'GET /api/recipes/traybake': () => ({ status: 200, body: current }),
      'POST /api/recipes/traybake/cooks': () => {
        current = recipe({ timesMade: 2, cooks: [cook('c9')] });
        return { status: 201, body: cook('c9') };
      },
    });
    const { router } = renderApp('/recipes/traybake/cook?serves=6');
    await userEvent.click(await screen.findByRole('button', { name: 'Next step' }));
    await userEvent.click(screen.getByRole('button', { name: 'Next step' }));
    expect(screen.getByText('Step 3 of 3')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Finish' }));

    expect(calls.find((c) => c.key === 'POST /api/recipes/traybake/cooks')?.body).toEqual({
      cookedOn: '2026-12-29',
      servings: 6,
    });
    expect(await screen.findByRole('heading', { name: 'How did it go?' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/recipes/traybake/cooks/c9');
    expect(localStorage.length).toBe(0);
  });

  it('says so when the cook can’t be saved, and stays on the last step', async () => {
    fakeWakeLock();
    fakeApi({
      ...signedIn,
      'GET /api/recipes/traybake': { status: 200, body: recipe({ steps: ['Serve.'] }) },
      'POST /api/recipes/traybake/cooks': { status: 500, body: { detail: 'Something went wrong.' } },
    });
    renderApp('/recipes/traybake/cook');
    await userEvent.click(await screen.findByRole('button', { name: 'Finish' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Couldn’t save that you made it.');
    expect(screen.getByRole('button', { name: 'Finish' })).toBeEnabled();
  });

  it('keeps the screen on, asks again when it comes back to the front, and lets go on leaving', async () => {
    const { request, held } = fakeWakeLock();
    server();
    renderApp('/recipes/traybake/cook');
    await screen.findByText('Step 1 of 3');
    expect(request).toHaveBeenCalledWith('screen');
    expect(screen.queryByText('Your screen may sleep while you cook.')).not.toBeInTheDocument();

    // The browser lets go of the lock when the page goes to the background.
    await act(async () => {
      held[0]!.released = true;
      setVisibility('hidden');
    });
    expect(request).toHaveBeenCalledTimes(1);
    await act(async () => setVisibility('visible'));
    expect(request).toHaveBeenCalledTimes(2);

    await userEvent.click(screen.getByRole('button', { name: 'Leave cook mode' }));
    expect(held[1]!.released).toBe(true);
  });

  it('says the screen may sleep where it can’t be kept on, and carries on', async () => {
    server();
    renderApp('/recipes/traybake/cook');
    expect(await screen.findByText('Your screen may sleep while you cook.')).toBeInTheDocument();
    expect(screen.getByText('Step 1 of 3')).toBeInTheDocument();
  });

  it('says the screen may sleep when keeping it on is refused', async () => {
    Object.defineProperty(navigator, 'wakeLock', {
      value: { request: vi.fn(async () => Promise.reject(new DOMException('Low battery', 'NotAllowedError'))) },
      configurable: true,
    });
    server();
    renderApp('/recipes/traybake/cook');
    expect(await screen.findByText('Your screen may sleep while you cook.')).toBeInTheDocument();
  });

  it('isn’t offered for a recipe with no method', async () => {
    server(recipe({ steps: [] }));
    renderApp('/recipes/traybake');
    expect(await screen.findByRole('button', { name: 'I made this' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Start cooking' })).not.toBeInTheDocument();
  });
});
