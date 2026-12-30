import { expect, test } from '@playwright/test';
import { apiPost, signUpViaApi } from './helpers';

test.beforeEach(async ({ page }) => {
  await signUpViaApi(page);
});

test('Find or swap shows the guide and uses a swap from the cupboard for this cook', async ({ page }) => {
  const traybake = await apiPost(page, '/api/recipes', {
    title: 'Gochujang traybake',
    servings: 4,
    ingredients: ['8 chicken thighs', '3 tbsp gochujang'],
  });
  for (const name of ['chilli flakes', 'soy sauce', 'honey']) await apiPost(page, '/api/cupboard', { name });

  await page.goto(`/recipes/${traybake.id}`);
  await page.getByRole('button', { name: 'Find or swap' }).click();
  const panel = page.getByRole('dialog', { name: 'Gochujang' });
  await expect(panel.getByRole('heading', { name: 'Commonly stocked at' })).toBeVisible();
  await expect(panel.getByText(/A guide, not live stock/)).toBeVisible();
  await expect(panel.getByRole('link', { name: /Lidl/ })).toHaveAttribute('href', /lidl\.co\.uk.*gochujang/);
  await expect(panel.getByText(/in stock/i)).toHaveCount(0);

  await panel.getByRole('button', { name: 'Use this instead' }).first().click();
  await expect(page.getByText('Swapped for this time. The recipe itself hasn’t changed.')).toBeVisible();
  await expect(page.getByText('Instead of gochujang, this time')).toBeVisible();
  // Everything the swap uses is in, so only the chicken needs buying.
  await expect(page.getByRole('button', { name: 'Add 1 thing to list' })).toBeVisible();
});

test('a tick while shopping at Lidl teaches the list, and Escape closes the panel', async ({ page }) => {
  const traybake = await apiPost(page, '/api/recipes', { title: 'Traybake', servings: 4, ingredients: ['8 chicken thighs'] });
  await apiPost(page, '/api/list/recipes', { recipeId: traybake.id });

  await page.goto('/list');
  await page.getByRole('group', { name: 'Shopping at' }).getByRole('button', { name: 'Lidl' }).click();
  await page.getByRole('checkbox', { name: /Chicken thighs/ }).click();
  await page.getByRole('button', { name: 'Finish shop' }).click();
  await expect(page.getByText('1 thing cleared.')).toBeVisible();

  await page.goto(`/recipes/${traybake.id}`);
  const shop = page.getByRole('button', { name: /: help me find chicken thighs$/ });
  await expect(shop).toHaveText('Lidl');
  await shop.click();
  const panel = page.getByRole('dialog', { name: 'Chicken thighs' });
  await expect(panel.getByText('Your list puts it under Lidl, the one time you’ve bought it.')).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(panel).toHaveCount(0);
  await expect(shop).toBeFocused();
});

// AI answers come from the app's built-in fake here (RECIPES_AI_FAKE in compose.dev.yaml).
test('asks AI for more ideas and other places only when tapped, each labelled as unchecked', async ({ page }) => {
  const fattoush = await apiPost(page, '/api/recipes', { title: 'Fattoush', servings: 4, ingredients: ['1 tbsp sumac'] });
  await page.goto(`/recipes/${fattoush.id}`);
  await page.getByRole('button', { name: 'Find or swap' }).click();
  const panel = page.getByRole('dialog', { name: 'Sumac' });

  await panel.getByRole('button', { name: 'Ask for more ideas' }).click();
  const idea = panel.getByText('Lemon juice and a pinch of sugar');
  await expect(idea).toBeVisible();
  await expect(panel.getByText('AI suggestion, not checked')).toHaveCount(1);
  await expect(panel.getByRole('button', { name: 'Ask for more ideas' })).toHaveCount(0);

  await panel.getByRole('button', { name: 'Look for other places to buy it' }).click();
  await expect(panel.getByRole('heading', { name: 'Other places to try' })).toBeVisible();
  await expect(panel.getByRole('link', { name: /^Example World Foods/ }).first()).toHaveAttribute('href', 'https://example.com/shop/sumac');
  await expect(panel.getByText('AI suggestion, not checked')).toHaveCount(2);
});
