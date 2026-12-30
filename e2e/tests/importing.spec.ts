import { expect, test } from '@playwright/test';
import { signUpViaApi } from './helpers';

// The app won't fetch private addresses, and these tests don't reach the internet, so link import
// is covered here by its refusal. Reading real pages is covered by the backend's tests.

test.beforeEach(async ({ page }) => {
  await signUpViaApi(page);
});

const PASTED = [
  'Leek and potato soup',
  'Serves 4',
  '',
  'Ingredients',
  '2 leeks, sliced',
  '500g potatoes, diced',
  '1 litre stock',
  '200g',
  '',
  'Method',
  '1. Soften the leeks in butter.',
  '2. Add the potatoes and stock and simmer for 20 minutes.',
  '3. Blend.',
].join('\n');

test('pasted text is sorted into a draft, checked and saved', async ({ page }) => {
  await page.goto('/recipes/new');
  const toggle = page.getByRole('button', { name: 'Paste the recipe text' });
  await expect(toggle).toHaveAttribute('aria-expanded', 'false');
  await toggle.click();
  await page.getByRole('textbox', { name: 'Recipe text' }).fill(PASTED);
  await page.getByRole('button', { name: 'Sort into a recipe' }).click();

  await expect(page.getByRole('heading', { level: 1, name: 'Check the recipe' })).toBeVisible();
  await expect(page.getByText('Sorted from the text you pasted. Check that each line landed in the right place.')).toBeVisible();
  await expect(page.getByRole('textbox', { name: 'Name' })).toHaveValue('Leek and potato soup');
  await expect(page.getByRole('spinbutton', { name: 'Serves' })).toHaveValue('4');
  const lines = page.getByRole('group', { name: 'Ingredients' });
  await expect(lines.getByRole('textbox')).toHaveCount(4);
  await expect(lines.getByText('Check this one')).toHaveCount(1);

  await lines.getByRole('button', { name: 'Remove 200g' }).click();
  await lines.getByRole('button', { name: 'Add an ingredient' }).click();
  await lines.getByRole('textbox', { name: 'Ingredient 4' }).fill('25g butter');
  await page.getByRole('button', { name: 'Save recipe' }).click();

  await expect(page.getByRole('heading', { level: 1, name: 'Leek and potato soup' })).toBeVisible();
  await expect(page.getByRole('status').filter({ hasText: 'Recipe saved.' })).toBeVisible();
  await expect(page.getByRole('region', { name: 'Ingredients' }).getByRole('listitem').locator('.ingredient-text')).toHaveText([
    '2 leeks, sliced',
    '500g potatoes, diced',
    '1 litre stock',
    '25g butter',
  ]);
  await expect(page.getByRole('listitem').filter({ hasText: 'Blend.' })).toBeVisible();
});

test('a link to a private address is refused', async ({ page }) => {
  await page.goto('/recipes/new');
  const link = page.getByRole('textbox', { name: 'Copy from a web page' });
  await link.fill('http://169.254.169.254/latest/meta-data/');
  await page.getByRole('button', { name: 'Fill in for me' }).click();
  await expect(page.getByText('That link goes to a private or local address, so the app won’t open it.')).toBeVisible();
  await expect(link).toBeFocused();
  await expect(page).toHaveURL(/\/recipes\/new$/);
});

test('a discarded draft is gone', async ({ page }) => {
  await page.goto('/recipes/new');
  await page.getByRole('button', { name: 'Paste the recipe text' }).click();
  await page.getByRole('textbox', { name: 'Recipe text' }).fill('Toast\n2 slices bread\nToast it.');
  await page.getByRole('button', { name: 'Sort into a recipe' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Check the recipe' })).toBeVisible();
  const draftUrl = page.url();

  await page.getByRole('button', { name: 'Discard this draft' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Add a recipe' })).toBeVisible();
  await page.goto(draftUrl);
  await expect(page.getByRole('heading', { level: 1, name: 'This draft has gone' })).toBeVisible();
});
