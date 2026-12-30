import type { Page } from '@playwright/test';
import { expect, test } from './fixtures';
import { unlockViaApi } from './helpers';

test.beforeEach(async ({ page }) => {
  await unlockViaApi(page);
});

const PASTED = [
  '8 chicken thighs',
  '',
  'For the sauce:',
  '3 tbsp gochujang',
  '600g/1lb 5oz sweet potatoes, in chunks',
  '½ tsp chilli flakes',
  '1 lime (optional)',
  'a good glug of oil',
  '200g',
].join('\n');

async function addTraybake(page: Page) {
  await page.goto('/');
  await page.getByRole('link', { name: 'Add a recipe' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Add a recipe' })).toBeVisible();
  await page.getByRole('textbox', { name: 'Name' }).fill('Gochujang chicken traybake');
  await page.getByRole('spinbutton', { name: 'Serves' }).fill('4');
  await page.getByRole('spinbutton', { name: 'Cooking, minutes' }).fill('50');
  await page.getByRole('textbox', { name: 'Ingredients, one per line' }).fill(PASTED);
  await page.getByRole('textbox', { name: 'Method, one step per line' }).fill('1. Heat the oven.\n2. Roast for 35 minutes.');
  await page.getByRole('textbox', { name: 'Tags, with commas between' }).fill('Weeknight');
  await page.getByRole('button', { name: 'Save recipe' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Gochujang chicken traybake' })).toBeVisible();
}

/** Each line's own text, without the shop or “Find it” at the end of the row. */
const ingredientRows = (page: Page) =>
  page.getByRole('region', { name: 'Ingredients' }).getByRole('listitem').locator('.ingredient-text');

test('a recipe made from pasted lines keeps the one it can’t read, and scales', async ({ page }) => {
  await addTraybake(page);
  await expect(page.getByRole('status').filter({ hasText: 'Recipe saved.' })).toBeVisible();
  await expect(page.getByText('50 min. Not made yet. Weeknight')).toBeVisible();
  await expect(page.getByRole('heading', { level: 3, name: 'For the sauce' })).toBeVisible();
  await expect(ingredientRows(page)).toHaveText([
    '8 chicken thighs',
    '3 tbsp gochujang',
    '600g sweet potatoes, in chunks',
    '½ tsp chilli flakes',
    '1 limeOptional',
    'a good glug of oil',
    '200g',
  ]);
  await expect(page.getByRole('list').filter({ hasText: 'Heat the oven.' }).getByRole('listitem')).toHaveText([
    'Heat the oven.',
    'Roast for 35 minutes.',
  ]);

  const portions = page.getByRole('group', { name: 'Portions' });
  await portions.getByRole('button', { name: 'More portions' }).click();
  await portions.getByRole('button', { name: 'More portions' }).click();
  await expect(portions).toContainText('Serves 6');
  await expect(ingredientRows(page)).toContainText([
    '12 chicken thighs',
    '4½ tbsp gochujang',
    '900g sweet potatoes, in chunks',
    '¾ tsp chilli flakes',
  ]);
  await expect(ingredientRows(page).last()).toHaveText('200gNot scaled');
});

test('a recipe can be edited, searched for, deleted and brought back', async ({ page }) => {
  await addTraybake(page);
  await page.getByRole('link', { name: 'Edit' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Edit recipe' })).toBeVisible();
  await expect(page.getByRole('textbox', { name: 'Ingredients, one per line' })).toHaveValue(
    /^8 chicken thighs\nFor the sauce:\n3 tbsp gochujang\n/,
  );
  await page.getByRole('textbox', { name: 'Name' }).fill('Sticky chicken traybake');
  await page.getByRole('button', { name: 'Save recipe' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Sticky chicken traybake' })).toBeVisible();

  await page.getByRole('link', { name: 'All recipes' }).click();
  const search = page.getByRole('searchbox', { name: 'Search recipes or ingredients' });
  const cards = page.getByRole('list', { name: 'Recipes' }).getByRole('link');
  for (const words of ['gochujang', 'weeknight', 'sticky']) {
    await search.fill(words);
    await expect(cards).toHaveCount(1);
  }
  await search.fill('tofu');
  await expect(page.getByText('Nothing matches.', { exact: false })).toBeVisible();
  await search.fill('');
  await expect(cards).toHaveCount(1);

  await cards.first().click();
  await page.getByRole('link', { name: 'Edit' }).click();
  await page.getByRole('button', { name: 'Delete recipe' }).click();
  await expect(page).toHaveURL(/\/$/);
  await expect(page.getByRole('heading', { name: 'Add your first recipe' })).toBeVisible();
  await page.getByRole('button', { name: 'Undo' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'is back' })).toBeVisible();
  await expect(cards).toHaveCount(1);
});

test('only a name is needed, and the form says so by the field', async ({ page }) => {
  await page.goto('/recipes/new');
  await page.getByRole('button', { name: 'Save recipe' }).click();
  const name = page.getByRole('textbox', { name: 'Name' });
  await expect(name).toBeFocused();
  await expect(name).toHaveAccessibleDescription('Add a name.');
  await name.fill('Toast');
  await name.press('Enter');
  await expect(page.getByRole('heading', { level: 1, name: 'Toast' })).toBeVisible();
  await expect(page.getByText('No ingredients yet.')).toBeVisible();
});

test('recipes lay out for the width', async ({ page }, testInfo) => {
  await addTraybake(page);
  await page.goto('/');
  const card = page.getByRole('list', { name: 'Recipes' }).getByRole('listitem').first();
  const picture = (await card.locator('img').boundingBox())!;
  const expected = { phone: [112, 112], tablet: [null, 150], browser: [null, 230] }[testInfo.project.name]!;
  if (expected[0]) expect(picture.width).toBe(expected[0]);
  expect(picture.height).toBe(expected[1]);
});
