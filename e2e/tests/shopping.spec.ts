import { expect, test } from '@playwright/test';
import { apiPost, signUpViaApi } from './helpers';

test.beforeEach(async ({ page }) => {
  await signUpViaApi(page);
});

test('adds a recipe in one tap, shops for it and fills the cupboard', async ({ page }) => {
  const curry = await apiPost(page, '/api/recipes', {
    title: 'Chickpea curry',
    servings: 4,
    ingredients: ['2 tins chickpeas', '200g spinach', '1 tin coconut milk', '2 tbsp medium curry powder'],
  });
  await apiPost(page, '/api/cupboard', { name: 'medium curry powder' });

  await page.goto(`/recipes/${curry.id}`);
  await expect(page.getByText('medium curry powder').locator('xpath=ancestor::li[1]')).toContainText('In cupboard');
  await page.getByRole('button', { name: 'Add 3 things to list' }).click();
  await expect(page.getByText('3 things added. Skipped medium curry powder, already in your cupboard.')).toBeVisible();
  await expect(page.getByRole('link', { name: 'On your list. View it' })).toBeVisible();

  await page.getByRole('link', { name: 'On your list. View it' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Shopping list' })).toBeVisible();
  await expect(page.getByText('3 things left')).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Not bought before' })).toBeVisible();

  // Move the spinach to Lidl, then tick the chickpeas and the spinach.
  await page.getByRole('button', { name: 'Set shop for spinach' }).click();
  await page.locator('.list-row-panel').getByRole('button', { name: 'Lidl', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Lidl' })).toBeVisible();
  await page.getByRole('checkbox', { name: /Chickpeas/ }).click();
  await page.getByRole('checkbox', { name: /Spinach/ }).click();
  await expect(page.getByText('1 thing left')).toBeVisible();

  // The chickpeas had no shop, so Finish shop asks where they came from.
  await page.getByRole('button', { name: 'Finish shop' }).click();
  const ask = page.getByRole('dialog', { name: 'Where did you get this?' });
  await expect(ask.getByText('Chickpeas. They’ll be under that shop next time.')).toBeVisible();
  await ask.getByRole('button', { name: 'Aldi' }).click();
  await expect(page.getByText('2 things cleared. Chickpeas added to your cupboard.')).toBeVisible();
  await expect(page.getByRole('checkbox', { name: /Coconut milk/ })).toBeVisible();

  await page.goto('/cupboard');
  const cupboard = page.getByRole('list', { name: 'In your cupboard' });
  await expect(cupboard.getByRole('listitem')).toHaveText([/Chickpeas/, /Medium curry powder/]);
});

test('takes one recipe off the list and keeps the other’s share', async ({ page }) => {
  const curry = await apiPost(page, '/api/recipes', { title: 'Chickpea curry', servings: 4, ingredients: ['3 cloves garlic'] });
  const mapo = await apiPost(page, '/api/recipes', { title: 'Mapo tofu', servings: 2, ingredients: ['3 cloves garlic'] });
  await apiPost(page, '/api/list/recipes', { recipeId: curry.id });
  await apiPost(page, '/api/list/recipes', { recipeId: mapo.id });

  await page.goto('/list');
  await expect(page.getByRole('checkbox', { name: /Garlic/ })).toContainText('6 cloves');
  await page.getByRole('button', { name: 'Remove Chickpea curry from the list' }).click();
  await expect(page.getByRole('checkbox', { name: /Garlic/ })).toContainText('3 cloves');
  await expect(page.getByRole('checkbox', { name: /Garlic/ })).toContainText('For Mapo tofu');
});
