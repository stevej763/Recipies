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
  const shop = page.getByRole('button', { name: 'Help me find chicken thighs' });
  await expect(shop).toHaveText('Lidl');
  await shop.click();
  const panel = page.getByRole('dialog', { name: 'Chicken thighs' });
  await expect(panel.getByText('Your list puts it under Lidl, the one time you’ve bought it.')).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(panel).toHaveCount(0);
  await expect(shop).toBeFocused();
});
