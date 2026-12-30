import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { fakeApi, signedIn } from '../../test/fakeApi';
import { renderApp } from '../../test/render';
import type { IngredientLine, Recipe, RecipeSummary } from './api';

const summary = (title: string, extra: Partial<RecipeSummary> = {}): RecipeSummary => ({
  id: title.toLowerCase().replace(/\W+/g, '-'),
  title,
  tags: [],
  toBuy: 3,
  timesMade: 0,
  onList: false,
  ...extra,
});

const line = (text: string, extra: Partial<IngredientLine> = {}): IngredientLine => ({
  id: text,
  text,
  optional: false,
  needsCheck: false,
  inCupboard: false,
  inGuide: false,
  ...extra,
});

const traybake: Recipe = {
  id: 'traybake',
  title: 'Gochujang chicken traybake',
  servings: 4,
  prepMinutes: 10,
  cookMinutes: 40,
  version: 3,
  tags: ['Weeknight'],
  timesMade: 0,
  cooks: [],
  coverPicked: false,
  toBuy: 4,
  onList: false,
  sourceUrl: 'https://www.example.com/traybake',
  ingredients: [
    line('8 chicken thighs', { quantity: 8, name: 'chicken thighs' }),
    line('3 tbsp gochujang', { quantity: 3, unit: 'tbsp', name: 'gochujang', section: 'For the sauce' }),
    line('600g sweet potatoes, in chunks', {
      quantity: 600,
      unit: 'g',
      name: 'sweet potatoes',
      preparation: 'in chunks',
      section: 'For the sauce',
    }),
    line('a good glug of oil', { name: 'a good glug of oil' }),
    line('200g', { needsCheck: true }),
  ],
  steps: ['Heat the oven to 200°C.', 'Roast for 35 minutes.'],
};

describe('Recipes', () => {
  it('lists recipes with their time and whether they’ve been made', async () => {
    fakeApi({
      ...signedIn,
      'GET /api/recipes': {
        status: 200,
        body: [summary('Mapo tofu', { prepMinutes: 10, cookMinutes: 20 }), summary('Shepherd’s pie', { cookMinutes: 80 })],
      },
    });
    renderApp('/');
    const list = await screen.findByRole('list', { name: 'Recipes' });
    const cards = within(list).getAllByRole('link');
    expect(cards.map((c) => c.textContent)).toEqual([
      'Mapo tofu30 min. Not made yetBuy 3 things',
      'Shepherd’s pie1 hr 20 min. Not made yetBuy 3 things',
    ]);
    expect(cards[0]).toHaveAttribute('href', '/recipes/mapo-tofu');
  });

  it('searches as you type and filters with the chips', async () => {
    const calls = fakeApi({
      ...signedIn,
      'GET /api/recipes': { status: 200, body: [summary('Mapo tofu'), summary('Curry')] },
      'GET /api/recipes?q=tofu': { status: 200, body: [summary('Mapo tofu')] },
      'GET /api/recipes?q=tofu&show=few-to-buy': { status: 200, body: [] },
    });
    const { router } = renderApp('/');
    await screen.findByText('Curry');

    await userEvent.type(screen.getByRole('searchbox', { name: 'Search recipes or ingredients' }), 'tofu');
    await waitFor(() => expect(screen.queryByText('Curry')).not.toBeInTheDocument());
    expect(router.state.location.search).toBe('?q=tofu');

    const chips = screen.getByRole('group', { name: 'Show' });
    expect(within(chips).getByRole('button', { name: 'All' })).toHaveAttribute('aria-pressed', 'true');
    await userEvent.click(within(chips).getByRole('button', { name: 'Few to buy' }));
    expect(await screen.findByText(/Nothing matches/)).toBeInTheDocument();
    expect(within(chips).getByRole('button', { name: 'Few to buy' })).toHaveAttribute('aria-pressed', 'true');
    expect(calls.map((c) => c.key)).toContain('GET /api/recipes?q=tofu&show=few-to-buy');
  });

  it('invites a first recipe when there are none', async () => {
    fakeApi({ ...signedIn, 'GET /api/recipes': { status: 200, body: [] } });
    renderApp('/');
    expect(await screen.findByRole('heading', { name: 'Add your first recipe' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Type it in' })).toHaveAttribute('href', '/recipes/new');
  });
});

describe('A recipe', () => {
  it('shows ingredients by section and scales them with the portions', async () => {
    fakeApi({ ...signedIn, 'GET /api/recipes/traybake': { status: 200, body: traybake } });
    renderApp('/recipes/traybake');

    expect(await screen.findByRole('heading', { level: 1, name: traybake.title })).toBeInTheDocument();
    expect(screen.getByText('50 min. Not made yet. Weeknight')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /example\.com/ })).toHaveAttribute('href', traybake.sourceUrl);
    expect(screen.getByRole('heading', { level: 3, name: 'For the sauce' })).toBeInTheDocument();

    const items = () => screen.getAllByRole('listitem').map((li) => li.textContent);
    expect(items()).toEqual([
      '8 chicken thighs',
      '3 tbsp gochujang',
      '600g sweet potatoes, in chunks',
      'a good glug of oil',
      '200g',
      'Heat the oven to 200°C.',
      'Roast for 35 minutes.',
    ]);

    const portions = screen.getByRole('group', { name: 'Portions' });
    await userEvent.click(within(portions).getByRole('button', { name: 'Fewer portions' }));
    await userEvent.click(within(portions).getByRole('button', { name: 'Fewer portions' }));
    expect(within(portions).getByText('Serves 2')).toBeInTheDocument();
    expect(items().slice(0, 5)).toEqual([
      '4 chicken thighs',
      '1½ tbsp gochujang',
      '300g sweet potatoes, in chunks',
      'a good glug of oil',
      '200gNot scaled',
    ]);
  });

  it('says so when a recipe isn’t there', async () => {
    fakeApi({ ...signedIn, 'GET /api/recipes/gone': { status: 404, body: { detail: 'Not found.' } } });
    renderApp('/recipes/gone');
    expect(await screen.findByRole('heading', { name: 'Recipe not found' })).toBeInTheDocument();
  });
});

describe('Adding and editing', () => {
  it('needs a name, then saves the lines as typed and opens the recipe', async () => {
    const calls = fakeApi({
      ...signedIn,
      'POST /api/recipes': { status: 201, body: { ...traybake, id: 'new-one', title: 'Soup' } },
      'GET /api/recipes/new-one': { status: 200, body: { ...traybake, id: 'new-one', title: 'Soup' } },
    });
    const { router } = renderApp('/recipes/new');
    expect(await screen.findByRole('heading', { level: 1, name: 'Add a recipe' })).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Save recipe' }));
    const name = screen.getByRole('textbox', { name: 'Name' });
    expect(name).toHaveAttribute('aria-invalid', 'true');
    expect(name).toHaveAccessibleDescription('Add a name.');
    await waitFor(() => expect(name).toHaveFocus());

    await userEvent.type(name, 'Soup');
    await userEvent.type(screen.getByRole('spinbutton', { name: 'Serves' }), '4');
    await userEvent.type(
      screen.getByRole('textbox', { name: 'Ingredients, one per line' }),
      '3 leeks{enter}{enter}500g potatoes{enter}',
    );
    await userEvent.type(screen.getByRole('textbox', { name: 'Method, one step per line' }), 'Soften the leeks.');
    await userEvent.type(screen.getByRole('textbox', { name: 'Tags, with commas between' }), 'Freezer, winter');
    await userEvent.click(screen.getByRole('button', { name: 'Save recipe' }));

    await waitFor(() => expect(router.state.location.pathname).toBe('/recipes/new-one'));
    expect(await screen.findByText('Recipe saved.')).toBeInTheDocument();
    expect(calls.find((c) => c.key === 'POST /api/recipes')?.body).toEqual({
      title: 'Soup',
      servings: 4,
      ingredients: ['3 leeks', '500g potatoes'],
      steps: ['Soften the leeks.'],
      tags: ['Freezer', 'winter'],
    });
  });

  it('fills the form from the recipe, with section headings, and sends the version', async () => {
    const calls = fakeApi({
      ...signedIn,
      'GET /api/recipes/traybake': { status: 200, body: traybake },
      'PUT /api/recipes/traybake': {
        status: 409,
        body: { detail: 'This recipe was changed somewhere else. Reload it to see the latest version, then make your change again.' },
      },
    });
    renderApp('/recipes/traybake/edit');
    expect(await screen.findByRole('heading', { level: 1, name: 'Edit recipe' })).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'Ingredients, one per line' })).toHaveValue(
      '8 chicken thighs\nFor the sauce:\n3 tbsp gochujang\n600g sweet potatoes, in chunks\na good glug of oil\n200g',
    );
    expect(screen.getByRole('textbox', { name: 'Tags, with commas between' })).toHaveValue('Weeknight');

    await userEvent.click(screen.getByRole('button', { name: 'Save recipe' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('changed somewhere else');
    expect(calls.find((c) => c.key === 'PUT /api/recipes/traybake')?.body).toMatchObject({ version: 3 });
  });

  it('deletes with a way to undo', async () => {
    const calls = fakeApi({
      ...signedIn,
      'GET /api/recipes/traybake': { status: 200, body: traybake },
      'DELETE /api/recipes/traybake': { status: 204 },
      'POST /api/recipes/traybake/restore': { status: 200, body: traybake },
      'GET /api/recipes': { status: 200, body: [] },
    });
    const { router } = renderApp('/recipes/traybake/edit');
    await userEvent.click(await screen.findByRole('button', { name: 'Delete recipe' }));

    await waitFor(() => expect(router.state.location.pathname).toBe('/'));
    expect(await screen.findByText('‘Gochujang chicken traybake’ deleted.')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Undo' }));
    expect(await screen.findByText('‘Gochujang chicken traybake’ is back.')).toBeInTheDocument();
    expect(calls.map((c) => c.key)).toContain('POST /api/recipes/traybake/restore');
  });
});
