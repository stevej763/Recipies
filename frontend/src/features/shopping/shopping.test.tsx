import { describe, expect, it } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeApi, signedIn } from '../../test/fakeApi';
import { renderApp } from '../../test/render';
import type { Recipe } from '../recipe/api';
import type { CupboardItem, Item, Preview, Shop, ShoppingList } from './api';

const shops: Shop[] = [
  { id: 'aldi', name: 'Aldi' },
  { id: 'tesco', name: 'Tesco' },
  { id: 'lidl', name: 'Lidl' },
];

const item = (name: string, extra: Partial<Item> = {}): Item => ({
  id: name.replace(/\W+/g, '-'),
  name,
  ingredientId: `ing-${name}`,
  amounts: [],
  forRecipes: [],
  checked: false,
  recorded: false,
  keeps: false,
  version: 0,
  tryAt: [],
  ...extra,
});

const list = (items: Item[], batches: ShoppingList['batches'] = []): ShoppingList => ({ items, batches });

const curryList = list(
  [
    item('chickpeas', { amounts: [{ quantity: 2, unit: 'tin' }], forRecipes: ['Chickpea curry'], shopName: 'Aldi', shopId: 'aldi', keeps: true }),
    item('spinach', { amounts: [{ quantity: 200, unit: 'g' }], forRecipes: ['Chickpea curry'], shopName: 'Aldi', shopId: 'aldi' }),
    item('onion', { amounts: [{ quantity: 1 }, { quantity: 100, unit: 'g' }], forRecipes: ['Chickpea curry', 'Mapo tofu'], shopName: 'Aldi', shopId: 'aldi' }),
    item('coconut milk', { amounts: [{ quantity: 1, unit: 'tin' }], forRecipes: ['Chickpea curry'], shopName: 'Tesco', shopId: 'tesco' }),
    item('doubanjiang', { amounts: [{ quantity: 2, unit: 'tbsp' }], forRecipes: ['Mapo tofu'] }),
    item('kitchen roll'),
  ],
  [
    { id: 'b1', recipeId: 'curry', title: 'Chickpea curry', servings: 4 },
    { id: 'b2', recipeId: 'mapo', title: 'Mapo tofu', servings: 2 },
  ],
);

const recipe = (extra: Partial<Recipe> = {}): Recipe => ({
  id: 'traybake',
  title: 'Gochujang chicken traybake',
  servings: 4,
  version: 1,
  tags: [],
  ingredients: [
    { id: 'l1', text: '8 chicken thighs', name: 'chicken thighs', quantity: 8, optional: false, needsCheck: false, inCupboard: false, inGuide: false },
    { id: 'l2', text: '2 tbsp soy sauce', name: 'soy sauce', quantity: 2, unit: 'tbsp', optional: false, needsCheck: false, inCupboard: true, inGuide: false },
  ],
  steps: [],
  timesMade: 0,
  cooks: [],
  coverPicked: false,
  toBuy: 1,
  onList: false,
  ...extra,
});

const preview: Preview = {
  recipeId: 'traybake',
  title: 'Gochujang chicken traybake',
  servings: 4,
  onList: true,
  lines: [
    { lineId: 'l1', text: '8 chicken thighs', name: 'chicken thighs', quantity: 8, inCupboard: false, optional: false, needsCheck: false, chosen: true },
    { lineId: 'l2', text: '2 tbsp soy sauce', name: 'soy sauce', quantity: 2, unit: 'tbsp', inCupboard: true, optional: false, needsCheck: false, chosen: false },
  ],
};

describe('Shopping list', () => {
  it('groups items by shop, biggest first, with “Not bought before” last', async () => {
    fakeApi({ ...signedIn, 'GET /api/list': { status: 200, body: curryList }, 'GET /api/shops': { status: 200, body: shops } });
    renderApp('/list');

    expect(await screen.findByText('6 things left')).toBeInTheDocument();
    const groups = screen.getAllByRole('region').filter((r) => r.classList.contains('shop-group'));
    expect(groups.map((g) => within(g).getByRole('heading').textContent)).toEqual(['Aldi', 'Tesco', 'Not bought before']);
    expect(within(groups[2]!).getByText('When you’ve bought these, the app will remember where.')).toBeInTheDocument();

    const onion = screen.getByRole('checkbox', { name: /Onion/ });
    expect(onion).toHaveTextContent('Onion 1 + 100gFor Chickpea curry, Mapo tofu');
    expect(screen.getByRole('checkbox', { name: /Chickpeas/ })).toHaveTextContent('Chickpeas 2 tins');
    expect(screen.getByRole('checkbox', { name: /Kitchen roll/ })).toHaveTextContent('Added by you');
    expect(screen.getByRole('button', { name: 'Set shop for doubanjiang' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Finish shop' })).not.toBeInTheDocument();

    const nav = screen.getAllByRole('navigation', { name: 'Main' })[0]!;
    expect(within(nav).getByText('6')).toBeInTheDocument();
  });

  it('ticks an item with its version, then finishes the shop', async () => {
    let current = curryList;
    const calls = fakeApi({
      ...signedIn,
      'GET /api/list': () => ({ status: 200, body: current }),
      'GET /api/shops': { status: 200, body: shops },
      'PATCH /api/list/items/chickpeas': () => {
        current = list(current.items.map((i) => (i.id === 'chickpeas' ? { ...i, checked: true, recorded: true, version: 1 } : i)), current.batches);
        return { status: 200, body: current };
      },
      'POST /api/list/finish': () => {
        current = list(current.items.filter((i) => !i.checked), current.batches);
        return { status: 200, body: { list: current, cleared: 1, toCupboard: ['chickpeas'] } };
      },
    });
    renderApp('/list');

    const chickpeas = await screen.findByRole('checkbox', { name: /Chickpeas/ });
    await userEvent.click(chickpeas);
    expect(calls.find((c) => c.key === 'PATCH /api/list/items/chickpeas')?.body).toEqual({ version: 0, checked: true });
    await waitFor(() => expect(screen.getByRole('checkbox', { name: /Chickpeas/ })).toHaveAttribute('aria-checked', 'true'));
    expect(screen.getByText('5 things left')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Finish shop' }));
    expect(await screen.findByText('1 thing cleared. Chickpeas added to your cupboard.')).toBeInTheDocument();
    expect(screen.queryByRole('checkbox', { name: /Chickpeas/ })).not.toBeInTheDocument();
  });

  it('moves an item to a shop, says whether it keeps, and removes it', async () => {
    let current = curryList;
    const calls = fakeApi({
      ...signedIn,
      'GET /api/list': () => ({ status: 200, body: current }),
      'GET /api/shops': { status: 200, body: shops },
      'PATCH /api/list/items/doubanjiang': () => ({ status: 200, body: current }),
      'DELETE /api/list/items/doubanjiang': () => {
        current = list(current.items.filter((i) => i.id !== 'doubanjiang'), current.batches);
        return { status: 200, body: current };
      },
    });
    renderApp('/list');

    await userEvent.click(await screen.findByRole('button', { name: 'Set shop for doubanjiang' }));
    expect(screen.getByText('Where will you get it?')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('checkbox', { name: 'Put in the cupboard after Finish shop' }));
    expect(calls.at(-1)?.body).toEqual({ version: 0, keeps: true });
    const panel = document.querySelector<HTMLElement>('.list-row-panel')!;
    await userEvent.click(within(panel).getByRole('button', { name: 'Lidl' }));
    expect(calls.at(-1)?.body).toEqual({ version: 0, shopId: 'lidl' });
    expect(await screen.findByText('Moved to Lidl. Tick it off there and it’ll stay under Lidl.')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Set shop for doubanjiang' }));
    await userEvent.click(screen.getByRole('button', { name: 'Remove from list' }));
    await waitFor(() => expect(screen.queryByRole('checkbox', { name: /Doubanjiang/ })).not.toBeInTheDocument());
  });

  it('adds something typed by hand', async () => {
    let current = list([]);
    const calls = fakeApi({
      ...signedIn,
      'GET /api/list': () => ({ status: 200, body: current }),
      'GET /api/shops': { status: 200, body: shops },
      'POST /api/list/items': () => {
        current = list([item('lemons', { amounts: [{ quantity: 2 }] })]);
        return { status: 201, body: current };
      },
    });
    renderApp('/list');
    expect(await screen.findByText('Your list is empty. Pick a recipe and add everything it needs in one go.')).toBeInTheDocument();

    await userEvent.type(screen.getByRole('textbox', { name: 'Add something else' }), '2 lemons{Enter}');
    expect(calls.find((c) => c.key === 'POST /api/list/items')?.body).toEqual({ text: '2 lemons' });
    expect(await screen.findByRole('checkbox', { name: /Lemons/ })).toHaveTextContent('Lemons 2');
    expect(screen.getByRole('textbox', { name: 'Add something else' })).toHaveValue('');
  });

  it('takes one recipe off the list', async () => {
    let current = curryList;
    fakeApi({
      ...signedIn,
      'GET /api/list': () => ({ status: 200, body: current }),
      'GET /api/shops': { status: 200, body: shops },
      'DELETE /api/list/batches/b2': () => {
        current = list(current.items.filter((i) => i.id !== 'doubanjiang'), [current.batches[0]!]);
        return { status: 200, body: current };
      },
    });
    renderApp('/list');

    const recipes = await screen.findByRole('region', { name: 'Recipes on this list' });
    await userEvent.click(within(recipes).getByRole('button', { name: 'Take Mapo tofu off the list' }));
    expect(await screen.findByText('Mapo tofu taken off your list. Other recipes’ amounts are unchanged.')).toBeInTheDocument();
    expect(within(recipes).queryByText('Mapo tofu')).not.toBeInTheDocument();
  });
});

describe('Adding a recipe to the list', () => {
  it('adds in one tap, names what it skipped, and Change opens what to buy', async () => {
    let current = recipe();
    const calls = fakeApi({
      ...signedIn,
      'GET /api/list': { status: 200, body: list([]) },
      'GET /api/recipes/traybake': () => ({ status: 200, body: current }),
      'POST /api/list/recipes': () => {
        current = recipe({ onList: true });
        return { status: 201, body: { list: list([item('chicken thighs')]), batchId: 'b9', added: 1, skipped: ['soy sauce'] } };
      },
      'POST /api/list/preview': { status: 200, body: preview },
      'PUT /api/list/batches/b9': { status: 200, body: list([item('chicken thighs'), item('soy sauce')]) },
    });
    renderApp('/recipes/traybake');

    const soy = await screen.findByText('soy sauce');
    expect(soy.closest('li')).toHaveTextContent('In cupboard');
    await userEvent.click(screen.getByRole('button', { name: 'Add 1 thing to list' }));
    expect(calls.find((c) => c.key === 'POST /api/list/recipes')?.body).toEqual({
      recipeId: 'traybake',
      servings: 4,
      anotherBatch: false,
    });
    expect(await screen.findByText('1 thing added. Skipped soy sauce, already in your cupboard.')).toBeInTheDocument();
    expect(await screen.findByRole('link', { name: 'On your list. View it' })).toHaveAttribute('href', '/list');

    await userEvent.click(screen.getByRole('button', { name: 'Change' }));
    const dialog = await screen.findByRole('dialog', { name: 'What to buy' });
    expect(calls.find((c) => c.key === 'POST /api/list/preview')?.body).toEqual({ recipeId: 'traybake', servings: 4, batchId: 'b9' });
    const soyLine = await within(dialog).findByRole('checkbox', { name: /2 tbsp soy sauce/ });
    expect(soyLine).toHaveAttribute('aria-checked', 'false');
    expect(soyLine).toHaveTextContent('In your cupboard');
    await userEvent.click(soyLine);
    await userEvent.click(within(dialog).getByRole('button', { name: 'Done' }));

    expect(calls.find((c) => c.key === 'PUT /api/list/batches/b9')?.body).toEqual({ lineIds: ['l1', 'l2'] });
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('a card already on the list links to it', async () => {
    fakeApi({
      ...signedIn,
      'GET /api/list': { status: 200, body: list([]) },
      'GET /api/recipes': { status: 200, body: [{ id: 'traybake', title: 'Gochujang chicken traybake', tags: [], toBuy: 1, timesMade: 0, onList: true }] },
      'POST /api/list/recipes': { status: 201, body: { list: list([]), batchId: 'b10', added: 1, skipped: [] } },
    });
    renderApp('/');

    const card = (await screen.findByText('Gochujang chicken traybake')).closest('li')!;
    expect(card).toHaveTextContent('On your list');
    expect(within(card).getByRole('link', { name: 'View shopping list' })).toHaveAttribute('href', '/list');
  });

  it('asks before adding a second batch', async () => {
    const calls = fakeApi({
      ...signedIn,
      'GET /api/list': { status: 200, body: list([]) },
      'GET /api/recipes': { status: 200, body: [{ id: 'traybake', title: 'Gochujang chicken traybake', tags: [], toBuy: 1, timesMade: 0, onList: false }] },
      'POST /api/list/recipes': (init) => {
        const body = JSON.parse(String(init.body)) as { anotherBatch?: boolean };
        return body.anotherBatch
          ? { status: 201, body: { list: list([]), batchId: 'b10', added: 1, skipped: [] } }
          : { status: 409, body: { detail: 'This recipe is already on your list.', alreadyOnList: true } };
      },
    });
    renderApp('/');

    const add = await screen.findByRole('button', { name: 'Add ingredients for Gochujang chicken traybake to shopping list' });
    await userEvent.click(add);
    const dialog = await screen.findByRole('dialog', { name: 'Already on your list' });
    expect(dialog).toHaveTextContent('Gochujang chicken traybake is already on your list.');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Add another batch' }));
    expect(calls.filter((c) => c.key === 'POST /api/list/recipes').at(-1)?.body).toEqual({
      recipeId: 'traybake',
      anotherBatch: true,
    });
    expect(await screen.findByText('1 thing added.')).toBeInTheDocument();
  });

  it('closes a pop-up with Escape and gives focus back', async () => {
    fakeApi({
      ...signedIn,
      'GET /api/list': { status: 200, body: list([]) },
      'GET /api/recipes/traybake': { status: 200, body: recipe({ onList: false }) },
      'POST /api/list/recipes': { status: 409, body: { detail: 'Already on your list.', alreadyOnList: true } },
    });
    renderApp('/recipes/traybake');

    const add = await screen.findByRole('button', { name: 'Add 1 thing to list' });
    await userEvent.click(add);
    const dialog = await screen.findByRole('dialog', { name: 'Already on your list' });
    expect(within(dialog).getByRole('button', { name: 'Add another batch' })).toHaveFocus();
    await userEvent.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(add).toHaveFocus();
  });
});

describe('Cupboard', () => {
  const cupboard: CupboardItem[] = [
    { ingredientId: 'rice', name: 'basmati rice', alwaysHave: false },
    { ingredientId: 'oil', name: 'olive oil', alwaysHave: true },
  ];

  it('lists what’s in, marks staples and runs out to the list', async () => {
    let current = cupboard;
    const calls = fakeApi({
      ...signedIn,
      'GET /api/list': { status: 200, body: list([]) },
      'GET /api/cupboard': () => ({ status: 200, body: current }),
      'PUT /api/cupboard/rice': () => {
        current = current.map((c) => (c.ingredientId === 'rice' ? { ...c, alwaysHave: true } : c));
        return { status: 200, body: current };
      },
      'DELETE /api/cupboard/oil?addToList=true': () => {
        current = current.filter((c) => c.ingredientId !== 'oil');
        return { status: 200, body: current };
      },
    });
    renderApp('/cupboard');

    const items = await screen.findByRole('list', { name: 'In your cupboard' });
    expect(within(items).getAllByRole('listitem').map((li) => li.textContent)).toEqual([
      'Basmati riceRun out',
      'Olive oilAlways haveRun out',
    ]);
    const star = screen.getByRole('button', { name: 'Always have basmati rice' });
    expect(star).toHaveAttribute('aria-pressed', 'false');
    await userEvent.click(star);
    expect(calls.find((c) => c.key === 'PUT /api/cupboard/rice')?.body).toEqual({ alwaysHave: true });
    await waitFor(() => expect(screen.getByRole('button', { name: 'Always have basmati rice' })).toHaveAttribute('aria-pressed', 'true'));

    await userEvent.click(screen.getByRole('button', { name: 'Run out of olive oil' }));
    expect(await screen.findByText('Olive oil moved to your shopping list.')).toBeInTheDocument();
    expect(screen.queryByText('Olive oil')).not.toBeInTheDocument();
  });

  it('adds to the cupboard', async () => {
    let current: CupboardItem[] = [];
    const calls = fakeApi({
      ...signedIn,
      'GET /api/list': { status: 200, body: list([]) },
      'GET /api/cupboard': () => ({ status: 200, body: current }),
      'POST /api/cupboard': () => {
        current = [{ ingredientId: 'salt', name: 'salt', alwaysHave: false }];
        return { status: 201, body: current };
      },
    });
    renderApp('/cupboard');
    expect(await screen.findByText(/Nothing here yet/)).toBeInTheDocument();
    await userEvent.type(screen.getByRole('textbox', { name: 'Add to cupboard' }), 'salt{Enter}');
    expect(calls.find((c) => c.key === 'POST /api/cupboard')?.body).toEqual({ name: 'salt' });
    expect(await screen.findByText('Salt')).toBeInTheDocument();
  });
});

describe('Your shops', () => {
  it('moves a shop up, removes one and adds another', async () => {
    let current = shops;
    const calls = fakeApi({
      ...signedIn,
      'GET /api/list': { status: 200, body: list([]) },
      'GET /api/shops': () => ({ status: 200, body: current }),
      'PATCH /api/shops/tesco': () => {
        current = [shops[1]!, shops[0]!, shops[2]!];
        return { status: 200, body: current };
      },
      'DELETE /api/shops/lidl': () => {
        current = current.filter((s) => s.id !== 'lidl');
        return { status: 200, body: current };
      },
      'POST /api/shops': () => {
        current = [...current, { id: 'ms', name: 'M&S' }];
        return { status: 201, body: current };
      },
    });
    renderApp('/settings');

    expect(await screen.findByRole('button', { name: 'Move Aldi up' })).toBeDisabled();
    await userEvent.click(screen.getByRole('button', { name: 'Move Tesco up' }));
    expect(calls.find((c) => c.key === 'PATCH /api/shops/tesco')?.body).toEqual({ position: 0 });
    await waitFor(() => expect(screen.getByRole('button', { name: 'Move Tesco up' })).toBeDisabled());

    await userEvent.click(screen.getByRole('button', { name: 'Remove Lidl' }));
    await waitFor(() => expect(screen.queryByText('Lidl')).not.toBeInTheDocument());

    await userEvent.type(screen.getByRole('textbox', { name: 'Add a shop' }), 'M and S{Enter}');
    expect(calls.find((c) => c.key === 'POST /api/shops')?.body).toEqual({ name: 'M and S' });
    expect(await screen.findByText('M&S')).toBeInTheDocument();
  });
});
