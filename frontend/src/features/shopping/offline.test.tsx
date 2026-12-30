import { describe, expect, it } from 'vitest';
import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeApi, unlocked } from '../../test/fakeApi';
import { renderApp } from '../../test/render';
import { saveOnPhone } from '../../offline/phone';
import type { Item, Shop, ShoppingList } from './api';
import type { ListChange } from './changes';
import { waitingCount } from './sync';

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
  'GET /api/session': noSignal,
  'GET /api/list': noSignal,
  'GET /api/shops': noSignal,
  'GET /api/health': noSignal,
  'POST /api/list/changes': noSignal,
};

async function phoneHasCopy() {
  await saveOnPhone('session', unlocked['GET /api/session'].body);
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
      ...unlocked,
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
      ...unlocked,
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

  it('keeps changes not yet sent when this phone is locked, and sends them once it is unlocked', async () => {
    await phoneHasCopy();
    fakeApi(offline);
    const { router } = renderApp('/list');
    await userEvent.click(await screen.findByRole('checkbox', { name: /Spinach/ }));

    let isUnlocked = true;
    const calls = fakeApi({
      'GET /api/session': () => ({ status: 200, body: { pinChosen: true, unlocked: isUnlocked } }),
      'GET /api/list': { status: 200, body: list },
      'GET /api/shops': { status: 200, body: shops },
      'GET /api/health': { status: 200, body: { status: 'UP' } },
      'POST /api/session/lock': () => {
        isUnlocked = false;
        return { status: 204 };
      },
      'POST /api/session/unlock': () => {
        isUnlocked = true;
        return { status: 200, body: { pinChosen: true, unlocked: true } };
      },
      'POST /api/list/changes': () =>
        isUnlocked
          ? { status: 200, body: { list, finished: [] } }
          : { status: 401, body: { detail: 'Enter the PIN to make changes.' } },
    });
    await act(() => router.navigate('/settings'));
    await userEvent.click(await screen.findByRole('button', { name: 'Lock this device' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/start'));
    expect(waitingCount()).toBe(1);

    await userEvent.type(await screen.findByLabelText('PIN'), '2468');
    await userEvent.click(screen.getByRole('button', { name: 'Unlock' }));
    await act(() => router.navigate('/list'));
    await waitFor(() => expect(waitingCount()).toBe(0));
    const sent = calls.filter((c) => c.key === 'POST /api/list/changes').at(-1)!.body as Sent;
    expect(sent.changes.map((c) => c.type)).toEqual(['tick']);
  });
});
