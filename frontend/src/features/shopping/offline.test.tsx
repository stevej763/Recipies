import { describe, expect, it } from 'vitest';
import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeApi, signedIn } from '../../test/fakeApi';
import { renderApp } from '../../test/render';
import { saveOnPhone } from '../../offline/phone';
import type { Item, Shop, ShoppingList } from './api';
import type { ListChange } from './changes';

const NO_SIGNAL = 'No signal. Your ticks are saved on this phone.';

const shops: Shop[] = [
  { id: 'aldi', name: 'Aldi' },
  { id: 'lidl', name: 'Lidl' },
];

const item = (id: string, extra: Partial<Item> = {}): Item => ({
  id,
  name: id,
  ingredientId: `ing-${id}`,
  amounts: [],
  forRecipes: [],
  checked: false,
  recorded: false,
  keeps: false,
  version: 0,
  tryAt: [],
  ...extra,
});

const list: ShoppingList = {
  items: [item('spinach', { shopId: 'aldi', shopName: 'Aldi' }), item('chickpeas', { shopId: 'aldi', shopName: 'Aldi', keeps: true })],
  batches: [],
};

/** fetch failing as it does with no signal. */
const noSignal = () => {
  throw new TypeError('Failed to fetch');
};

const offline = {
  'GET /api/me': noSignal,
  'GET /api/list': noSignal,
  'GET /api/shops': noSignal,
  'GET /api/health': noSignal,
  'POST /api/list/changes': noSignal,
};

async function phoneHasCopy() {
  await saveOnPhone('owner', 'steve@example.com');
  await saveOnPhone('me', signedIn['GET /api/me'].body);
  await saveOnPhone('list', list);
  await saveOnPhone('shops', shops);
}

type Sent = { changes: ListChange[] };

describe('The list with poor signal', () => {
  it('opens from the phone’s copy, ticks offline, and sends each tick once signal returns', async () => {
    await phoneHasCopy();
    const offlineCalls = fakeApi(offline);
    renderApp('/list');

    expect(await screen.findByText(NO_SIGNAL)).toBeInTheDocument();
    await userEvent.click(await screen.findByRole('checkbox', { name: /Spinach/ }));
    expect(screen.getByRole('checkbox', { name: /Spinach/ })).toHaveAttribute('aria-checked', 'true');
    expect(screen.getByText('1 thing left')).toBeInTheDocument();
    const tried = offlineCalls.filter((c) => c.key === 'POST /api/list/changes');
    expect(tried.length).toBeGreaterThan(0);

    // Back in signal: the same change, with the same id and the time of the tick, is sent again.
    let current = list;
    const calls = fakeApi({
      ...signedIn,
      'GET /api/shops': { status: 200, body: shops },
      'GET /api/list': () => ({ status: 200, body: current }),
      'POST /api/list/changes': () => {
        current = { ...list, items: list.items.map((i) => (i.id === 'spinach' ? { ...i, checked: true, recorded: true } : i)) };
        return { status: 200, body: { list: current, finished: [] } };
      },
    });
    act(() => {
      window.dispatchEvent(new Event('online'));
    });

    await waitFor(() => expect(screen.queryByText(NO_SIGNAL)).not.toBeInTheDocument());
    const sent = calls.filter((c) => c.key === 'POST /api/list/changes').map((c) => c.body as Sent);
    expect(sent).toHaveLength(1);
    const tick = sent[0]!.changes[0]!;
    expect(tick).toMatchObject({ type: 'tick', itemId: 'spinach', checked: true });
    expect(tick.changeId).toBe((tried[0]!.body as Sent).changes[0]!.changeId);
    expect(tick.at).toBe((tried[0]!.body as Sent).changes[0]!.at);
    expect(screen.getByRole('checkbox', { name: /Spinach/ })).toHaveAttribute('aria-checked', 'true');
  });

  it('keeps showing changes still waiting on top of a fresh copy from the server', async () => {
    await phoneHasCopy();
    fakeApi(offline);
    renderApp('/list');
    await userEvent.click(await screen.findByRole('checkbox', { name: /Chickpeas/ }));

    // The list loads again but the changes can't be sent yet, as on a weak signal.
    fakeApi({
      ...signedIn,
      'GET /api/shops': { status: 200, body: shops },
      'GET /api/list': { status: 200, body: list },
      'POST /api/list/changes': noSignal,
      'GET /api/health': noSignal,
    });
    act(() => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    await waitFor(() => expect(screen.getByRole('checkbox', { name: /Chickpeas/ })).toHaveAttribute('aria-checked', 'true'));
  });

  it('adds, moves, removes and finishes with no signal', async () => {
    await phoneHasCopy();
    const calls = fakeApi(offline);
    renderApp('/list');

    await userEvent.type(await screen.findByRole('textbox', { name: 'Add something else' }), '2 lemons');
    await userEvent.click(screen.getByRole('button', { name: 'Add' }));
    expect(await screen.findByRole('checkbox', { name: /2 lemons/ })).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Move spinach' }));
    const panel = document.querySelector<HTMLElement>('.list-row-panel')!;
    await userEvent.click(within(panel).getByRole('button', { name: 'Lidl' }));
    const lidl = screen.getByRole('region', { name: 'Lidl' });
    expect(within(lidl).getByRole('checkbox', { name: /Spinach/ })).toBeInTheDocument();

    await userEvent.click(screen.getByRole('checkbox', { name: /Chickpeas/ }));
    await userEvent.click(screen.getByRole('button', { name: 'Finish shop' }));
    expect(await screen.findByText('1 thing cleared. Chickpeas will go in your cupboard when there’s signal.')).toBeInTheDocument();
    expect(screen.queryByRole('checkbox', { name: /Chickpeas/ })).not.toBeInTheDocument();

    const last = calls.filter((c) => c.key === 'POST /api/list/changes').at(-1)!.body as Sent;
    expect(last.changes.map((c) => c.type)).toEqual(['add', 'move', 'tick', 'finish']);
    expect(last.changes[0]).toMatchObject({ text: '2 lemons' });
    expect(last.changes[3]).toMatchObject({ itemIds: ['chickpeas'] });
    expect(new Set(last.changes.map((c) => c.changeId)).size).toBe(4);
  });

  it('warns before signing out with changes not yet sent', async () => {
    await phoneHasCopy();
    fakeApi(offline);
    const { router } = renderApp('/list');
    await userEvent.click(await screen.findByRole('checkbox', { name: /Spinach/ }));

    fakeApi({ ...offline, 'POST /api/auth/logout': { status: 204 } });
    await act(() => router.navigate('/settings'));
    await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }));
    const warning = await screen.findByRole('dialog', { name: 'Sign out and lose your changes?' });
    expect(within(warning).getByText(/1 change to your list hasn’t been sent/)).toBeInTheDocument();
    await userEvent.click(within(warning).getByRole('button', { name: 'Stay signed in' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/settings');
  });

  it('doesn’t show one account’s list to another signed in on the same phone', async () => {
    await phoneHasCopy();
    fakeApi({
      'GET /api/me': { status: 200, body: { email: 'someone.else@example.com' } },
      'GET /api/list': noSignal,
      'GET /api/shops': noSignal,
      'GET /api/health': noSignal,
      'POST /api/list/changes': noSignal,
    });
    renderApp('/list');

    expect(await screen.findByRole('alert')).toHaveTextContent('Couldn’t reach the app');
    expect(screen.queryByRole('checkbox', { name: /Spinach/ })).not.toBeInTheDocument();
  });
});
