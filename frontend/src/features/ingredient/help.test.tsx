import { describe, expect, it } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { aiLimit, aiOff, aiOn, fakeApi, listServer, sentChanges, unlocked } from '../../test/fakeApi';
import { renderApp } from '../../test/render';
import type { IngredientLine, Recipe } from '../recipe/api';
import type { Item, Shop, ShoppingList } from '../shopping/api';
import type { Help } from './api';

const shops: Shop[] = [
  { id: 'aldi', name: 'Aldi' },
  { id: 'tesco', name: 'Tesco' },
  { id: 'lidl', name: 'Lidl' },
];

const line = (text: string, extra: Partial<IngredientLine> = {}): IngredientLine => ({
  id: text,
  text,
  optional: false,
  needsCheck: false,
  inCupboard: false,
  inGuide: false,
  ...extra,
});

const recipe = (lines: IngredientLine[]): Recipe => ({
  id: 'traybake',
  title: 'Gochujang chicken traybake',
  servings: 4,
  version: 1,
  tags: [],
  ingredients: lines,
  steps: [],
  timesMade: 0,
  cooks: [],
  coverPicked: false,
  toBuy: 2,
  onList: false,
});

const traybake = recipe([
  line('8 chicken thighs', { name: 'chicken thighs', quantity: 8, ingredientId: 'thighs', shopName: 'Lidl' }),
  line('3 tbsp gochujang', { name: 'gochujang', quantity: 3, unit: 'tbsp', ingredientId: 'gochujang', inGuide: true }),
  line('2 tbsp soy sauce', { name: 'soy sauce', quantity: 2, unit: 'tbsp', ingredientId: 'soy', inCupboard: true }),
  line('1 lime', { name: 'lime', quantity: 1, ingredientId: 'lime' }),
]);

const gochujang: Help = {
  ingredientId: 'gochujang',
  name: 'gochujang',
  builtIn: true,
  inGuide: true,
  description: 'A thick Korean paste of chilli, fermented soya beans and rice.',
  aisle: 'World foods',
  inCupboard: false,
  bought: [{ shopId: 'tesco', shopName: 'Tesco', times: 2, lastOn: '2026-12-02' }],
  suggestion: { shopId: 'tesco', shopName: 'Tesco', pinned: false, reason: 'Tesco, both times you’ve bought it' },
  stocked: [
    { shopName: 'Tesco', where: 'World foods' },
    { shopName: 'Asda', where: 'World foods' },
  ],
  links: [{ shopName: 'Lidl', url: 'https://www.lidl.co.uk/q/search?q=gochujang' }],
  swaps: [
    {
      id: 'mix',
      name: 'Chilli flakes, soy sauce and honey',
      how: 'For each tablespoon, mix 1 tsp chilli flakes, 2 tsp soy sauce and 1 tsp honey.',
      effect: 'Thinner, but hot, salty and sweet.',
      origin: 'built_in',
      inCupboard: true,
      needs: [],
      worked: false,
      active: false,
    },
    {
      id: 'miso',
      name: 'Sriracha and white miso',
      how: 'For each tablespoon, mix 2 tsp sriracha with 1 tsp white miso.',
      allergen: 'Miso contains soya. Check the label.',
      origin: 'built_in',
      inCupboard: false,
      needs: ['sriracha', 'white miso'],
      worked: false,
      active: false,
    },
  ],
};

describe('Ingredient help', () => {
  it('shows the shop, “Find or swap” or “In cupboard” on each ingredient', async () => {
    fakeApi({ ...unlocked, 'GET /api/recipes/traybake': { status: 200, body: traybake } });
    renderApp('/recipes/traybake');

    expect(await screen.findByRole('button', { name: 'Lidl: help me find chicken thighs' })).toHaveTextContent('Lidl');
    expect(screen.getByRole('button', { name: 'Find or swap' })).toBeInTheDocument();
    expect(screen.getByText('In cupboard')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Find it: help me find lime' })).toHaveTextContent('Find it');
  });

  it('opens the panel with labelled places and swaps, and uses one for this cook', async () => {
    const calls = fakeApi({
      ...unlocked,
      'GET /api/recipes/traybake': { status: 200, body: traybake },
      'GET /api/ingredients/gochujang/help?recipeId=traybake': { status: 200, body: gochujang },
      'GET /api/shops': { status: 200, body: shops },
      'PUT /api/recipes/traybake/swaps/gochujang': { status: 204 },
    });
    renderApp('/recipes/traybake');

    await userEvent.click(await screen.findByRole('button', { name: 'Find or swap' }));
    const panel = await screen.findByRole('dialog', { name: 'Gochujang' });
    expect(within(panel).getByText(/A thick Korean paste/)).toBeInTheDocument();
    expect(await within(panel).findByRole('heading', { name: 'You bought it at' })).toBeInTheDocument();
    expect(within(panel).getByText('2 times, last on 2 Dec')).toBeInTheDocument();
    expect(within(panel).getByText('Your list puts it under Tesco, both times you’ve bought it.')).toBeInTheDocument();
    expect(within(panel).getByRole('heading', { name: 'Commonly stocked at' })).toBeInTheDocument();
    expect(within(panel).getByText(/A guide, not live stock\. This guide entry hasn’t been checked yet\./)).toBeInTheDocument();
    expect(within(panel).getByRole('link', { name: /^Lidl/ })).toHaveAttribute(
      'href',
      'https://www.lidl.co.uk/q/search?q=gochujang',
    );
    expect(within(panel).queryByText(/in stock/i)).not.toBeInTheDocument();

    const fromCupboard = within(panel).getByRole('heading', { name: 'Use what you have' }).closest('section')!;
    expect(within(fromCupboard).getByText('Chilli flakes, soy sauce and honey')).toBeInTheDocument();
    const other = within(panel).getByRole('heading', { name: 'Other swaps' }).closest('section')!;
    expect(within(other).getByText('You’d need sriracha and white miso')).toBeInTheDocument();
    expect(within(other).getByText('Miso contains soya. Check the label.')).toBeInTheDocument();

    await userEvent.click(within(fromCupboard).getByRole('button', { name: 'Use this instead' }));
    expect(calls.find((c) => c.key === 'PUT /api/recipes/traybake/swaps/gochujang')?.body).toEqual({ substitutionId: 'mix' });
    expect(await screen.findByText('Swapped for this time. The recipe itself hasn’t changed.')).toBeInTheDocument();
  });

  it('pins a shop', async () => {
    const calls = fakeApi({
      ...unlocked,
      'GET /api/recipes/traybake': { status: 200, body: traybake },
      'GET /api/ingredients/gochujang/help?recipeId=traybake': { status: 200, body: gochujang },
      'GET /api/shops': { status: 200, body: shops },
      'PUT /api/ingredients/gochujang/shop-pin': { status: 204 },
    });
    renderApp('/recipes/traybake');

    await userEvent.click(await screen.findByRole('button', { name: 'Find or swap' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Always get it at one shop' }));
    const choices = screen.getByRole('group', { name: 'Always get gochujang at' });
    await userEvent.click(within(choices).getByRole('button', { name: 'Aldi' }));
    expect(calls.find((c) => c.key === 'PUT /api/ingredients/gochujang/shop-pin')?.body).toEqual({ shopId: 'aldi' });
    expect(await screen.findByText('Pinned. Gochujang will always go under Aldi.')).toBeInTheDocument();
  });

  it('shows a swap in place of the ingredient for this cook', async () => {
    const swapped = recipe([
      line('3 tbsp gochujang', {
        name: 'gochujang',
        ingredientId: 'gochujang',
        inGuide: true,
        swap: { substitutionId: 'mix', name: 'Chilli flakes, soy sauce and honey' },
      }),
    ]);
    fakeApi({ ...unlocked, 'GET /api/recipes/traybake': { status: 200, body: swapped } });
    renderApp('/recipes/traybake');

    expect(await screen.findByText('Chilli flakes, soy sauce and honey')).toBeInTheDocument();
    expect(screen.getByText('Instead of gochujang, this time')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Change the swap for gochujang' })).toBeInTheDocument();
  });

  it('joins a typed ingredient to the built-in one', async () => {
    const mine: Help = { ...gochujang, ingredientId: 'paste', name: 'korean paste', builtIn: false, inGuide: false, description: undefined, stocked: [], swaps: [], bought: [], suggestion: undefined };
    const calls = fakeApi({
      ...unlocked,
      'GET /api/recipes/traybake': {
        status: 200,
        body: recipe([line('2 tbsp korean paste', { name: 'korean paste', ingredientId: 'paste' })]),
      },
      'GET /api/ingredients/paste/help?recipeId=traybake': { status: 200, body: mine },
      'GET /api/shops': { status: 200, body: shops },
      'GET /api/ingredients?q=gochujang': { status: 200, body: [{ id: 'gochujang', name: 'gochujang', builtIn: true }] },
      'POST /api/ingredients/paste/merge': { status: 200, body: { id: 'gochujang', name: 'gochujang', builtIn: true } },
    });
    renderApp('/recipes/traybake');

    await userEvent.click(await screen.findByRole('button', { name: /: help me find korean paste$/ }));
    const panel = await screen.findByRole('dialog', { name: 'Korean paste' });
    await userEvent.click(await within(panel).findByRole('button', { name: 'Same as another ingredient' }));
    await userEvent.type(within(panel).getByRole('textbox', { name: 'Which ingredient is it the same as?' }), 'gochujang');
    await userEvent.click(within(panel).getByRole('button', { name: 'Find' }));
    await userEvent.click(await within(panel).findByRole('button', { name: 'Korean paste is the same as gochujang' }));

    expect(calls.find((c) => c.key === 'POST /api/ingredients/paste/merge')?.body).toEqual({ keepId: 'gochujang' });
    expect(await screen.findByText('Done. “korean paste” is now another name for gochujang.')).toBeInTheDocument();
  });
});

const item = (name: string, extra: Partial<Item> = {}): Item => ({
  id: name,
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

describe('Shop learning on the list', () => {
  it('records the tick at the shop being shopped at', async () => {
    const current: ShoppingList = { items: [item('spinach', { shopId: 'aldi', shopName: 'Aldi' })], batches: [] };
    const calls = fakeApi({
      ...unlocked,
      'GET /api/list': { status: 200, body: current },
      'GET /api/shops': { status: 200, body: shops },
      ...listServer(current, shops).handlers,
    });
    renderApp('/list');

    const at = await screen.findByRole('group', { name: 'Shopping at' });
    await userEvent.click(within(at).getByRole('button', { name: 'Lidl' }));
    expect(within(at).getByRole('button', { name: 'Lidl' })).toHaveAttribute('aria-pressed', 'true');
    await userEvent.click(screen.getByRole('checkbox', { name: /Spinach/ }));
    expect(sentChanges(calls)).toEqual([{ type: 'tick', itemId: 'spinach', checked: true, boughtAt: 'lidl' }]);
  });

  it('suggests chains for something not bought before, and asks where at Finish shop', async () => {
    const current: ShoppingList = {
      items: [item('doubanjiang', { tryAt: ['Tesco', 'Waitrose'], checked: true }), item('spinach', { shopId: 'aldi', shopName: 'Aldi' })],
      batches: [],
    };
    const calls = fakeApi({
      ...unlocked,
      'GET /api/shops': { status: 200, body: shops },
      'GET /api/cupboard': { status: 200, body: [] },
      ...listServer(current, shops).handlers,
    });
    renderApp('/list');

    expect(await screen.findByText('Try Tesco or Waitrose')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Finish shop' }));
    const ask = await screen.findByRole('dialog', { name: 'Where did you get this?' });
    expect(within(ask).getByText('Doubanjiang. They’ll be under that shop next time.')).toBeInTheDocument();
    await userEvent.click(within(ask).getByRole('button', { name: 'Tesco' }));

    await waitFor(() =>
      expect(sentChanges(calls)).toEqual([
        { type: 'finish', itemIds: ['doubanjiang'], shops: [{ itemId: 'doubanjiang', shopId: 'tesco' }] },
      ]),
    );
    expect(await screen.findByText('1 thing cleared.')).toBeInTheDocument();
  });

  describe('AI ideas', () => {
    const open = async () => {
      renderApp('/recipes/traybake');
      await userEvent.click(await screen.findByRole('button', { name: 'Find or swap' }));
      return screen.findByRole('dialog', { name: 'Gochujang' });
    };
    const base = {
      ...unlocked,
      'GET /api/recipes/traybake': { status: 200, body: traybake },
      'GET /api/ingredients/gochujang/help?recipeId=traybake': { status: 200, body: gochujang },
      'GET /api/shops': { status: 200, body: shops },
    };
    const aiSwap = {
      id: 'ai1',
      name: 'Harissa and honey',
      how: 'Use the same amount.',
      effect: 'Smokier and less funky.',
      allergen: 'May add sesame. Check the label.',
      origin: 'ai' as const,
      inCupboard: false,
      needs: ['harissa', 'honey'],
      worked: false,
      active: false,
    };

    it('asks for more ideas only when tapped, and labels them as unchecked', async () => {
      const calls = fakeApi({
        ...base,
        ...aiOn,
        'POST /api/ingredients/gochujang/ideas?recipeId=traybake': {
          status: 200,
          body: { ...gochujang, ideasAskedOn: '2026-12-30', swaps: [...gochujang.swaps, aiSwap] },
        },
      });
      const panel = await open();
      const ask = await within(panel).findByRole('button', { name: 'Ask for more ideas' });
      expect(calls.some((c) => c.key.startsWith('POST'))).toBe(false);

      await userEvent.click(ask);
      expect(await within(panel).findByText('Harissa and honey')).toBeInTheDocument();
      const idea = within(panel).getByText('Harissa and honey').closest('li, article, div')!.parentElement!;
      expect(within(idea).getByText('AI suggestion, not checked')).toBeInTheDocument();
      expect(within(panel).getByText('May add sesame. Check the label.')).toBeInTheDocument();
      // Asked once: the button goes, for 90 days.
      expect(within(panel).queryByRole('button', { name: 'Ask for more ideas' })).not.toBeInTheDocument();
      expect(calls.filter((c) => c.key === 'POST /api/ingredients/gochujang/ideas?recipeId=traybake')).toHaveLength(1);
    });

    it('looks for other places on the web, with the sources it used', async () => {
      fakeApi({
        ...base,
        ...aiOn,
        'POST /api/ingredients/gochujang/places?recipeId=traybake': {
          status: 200,
          body: {
            ...gochujang,
            aiPlaces: {
              places: [{ name: 'Seoul Plaza', where: 'Korean shop in New Malden', url: 'https://seoulplaza.example/gochujang' }],
              sources: [{ title: 'Seoul Plaza: Gochujang', url: 'https://seoulplaza.example/gochujang' }],
              askedOn: '2026-12-30',
            },
          },
        },
      });
      const panel = await open();
      await userEvent.click(await within(panel).findByRole('button', { name: 'Look for other places to buy it' }));
      const place = await within(panel).findByRole('link', { name: /^Seoul Plaza\s*\(opens/ });
      expect(place).toHaveAttribute('href', 'https://seoulplaza.example/gochujang');
      expect(place).toHaveAttribute('target', '_blank');
      expect(within(panel).getByText('Korean shop in New Malden')).toBeInTheDocument();
      expect(within(panel).getAllByText('AI suggestion, not checked')).toHaveLength(1);
      expect(within(panel).getByRole('link', { name: /Seoul Plaza: Gochujang/ })).toBeInTheDocument();
      expect(within(panel).getByText(/From a web search on 30 Dec/)).toBeInTheDocument();
    });

    it('says “No ideas right now” when AI gives nothing, and keeps the rest of the panel', async () => {
      fakeApi({
        ...base,
        ...aiOn,
        'POST /api/ingredients/gochujang/ideas?recipeId=traybake': {
          status: 503,
          body: { detail: 'No ideas right now. Try again later.' },
        },
      });
      const panel = await open();
      await userEvent.click(await within(panel).findByRole('button', { name: 'Ask for more ideas' }));
      expect(await within(panel).findByRole('alert')).toHaveTextContent('No ideas right now.');
      expect(within(panel).getByText('Chilli flakes, soy sauce and honey')).toBeInTheDocument();
      expect(within(panel).getByRole('button', { name: 'Ask for more ideas' })).toBeEnabled();
    });

    it('shows when the month’s allowance starts again instead of the buttons', async () => {
      fakeApi({ ...base, ...aiLimit });
      const panel = await open();
      expect(
        await within(panel).findByText('This month’s AI allowance has been used up. It starts again on 1 January.'),
      ).toBeInTheDocument();
      expect(within(panel).queryByRole('button', { name: 'Ask for more ideas' })).not.toBeInTheDocument();
    });

    it('offers nothing from AI when there is no key', async () => {
      const calls = fakeApi({ ...base, ...aiOff });
      const panel = await open();
      expect(await within(panel).findByText('Chilli flakes, soy sauce and honey')).toBeInTheDocument();
      await waitFor(() => expect(calls.some((c) => c.key === 'GET /api/ai')).toBe(true));
      expect(within(panel).queryByRole('button', { name: /ideas|places/ })).not.toBeInTheDocument();
      expect(within(panel).queryByText(/AI/)).not.toBeInTheDocument();
    });
  });
});
