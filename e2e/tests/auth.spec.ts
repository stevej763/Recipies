import { expect, test } from './fixtures';
import { apiPost, PIN, unlockViaApi } from './helpers';

test('choose the PIN on first use, lock, and unlock again', async ({ page }) => {
  await page.goto('/');
  await expect(page).toHaveURL(/\/start$/);
  await expect(page.getByRole('heading', { name: 'Choose a PIN' })).toBeVisible();

  await page.getByLabel('PIN', { exact: true }).fill(PIN);
  await page.getByLabel('PIN again').fill(PIN);
  await page.getByRole('button', { name: 'Save PIN' }).click();
  await expect(page.getByRole('navigation', { name: 'Main' }).first()).toBeVisible();
  await expect(page).toHaveURL(/\/$/);

  await page.goto('/settings');
  await page.getByRole('button', { name: 'Lock this device' }).click();
  await expect(page).toHaveURL(/\/start$/);

  await page.goto('/cupboard');
  await expect(page).toHaveURL(/\/start\?next=%2Fcupboard$/);
  await page.getByLabel('PIN').fill(PIN);
  await page.getByRole('button', { name: 'Unlock' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Cupboard' })).toBeVisible();
});

test('a wrong PIN is refused', async ({ page, browser }) => {
  const other = await browser.newPage();
  await unlockViaApi(other);
  await other.close();

  await page.goto('/start');
  await page.getByLabel('PIN').fill('0000');
  await page.getByRole('button', { name: 'Unlock' }).click();
  await expect(page.getByRole('alert')).toHaveText('That PIN isn’t right. Try again.');
  await expect(page).toHaveURL(/\/start$/);
});

test('a short PIN gets a message beside the field', async ({ page }) => {
  await page.goto('/start');
  await page.getByLabel('PIN', { exact: true }).fill('12');
  await page.getByLabel('PIN again').fill('12');
  await page.getByRole('button', { name: 'Save PIN' }).click();
  const pin = page.getByLabel('PIN', { exact: true });
  await expect(pin).toHaveAttribute('aria-invalid', 'true');
  await expect(page.getByText('Use 4 to 8 numbers.').last()).toBeVisible();
  await expect(pin).toBeFocused();
});

test('just viewing recipes needs no PIN and changes nothing', async ({ page, browser }) => {
  const other = await browser.newPage();
  await unlockViaApi(other);
  const recipe = await apiPost(other, '/api/recipes', {
    title: 'Tarka dal',
    servings: 4,
    ingredients: ['250g red lentils'],
    steps: ['Rinse.', 'Simmer.'],
  });
  await other.close();

  await page.goto(`/recipes/${recipe.id}`);
  await expect(page).toHaveURL(/\/start\?next=/);
  await page.getByRole('link', { name: 'Just view recipes' }).click();
  await expect(page).toHaveURL(new RegExp(`/view/recipes/${recipe.id}$`));
  await expect(page.getByRole('heading', { level: 1, name: 'Tarka dal' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Edit' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'I made this' })).toHaveCount(0);

  await page.getByRole('link', { name: 'Start cooking' }).click();
  await page.getByRole('button', { name: 'Next step' }).click();
  await page.getByRole('button', { name: 'Finish' }).click();
  await expect(page).toHaveURL(new RegExp(`/view/recipes/${recipe.id}$`));
  await expect(page.getByText('Not made yet.')).toBeVisible();

  await page.getByRole('link', { name: 'Enter PIN' }).click();
  await page.getByLabel('PIN').fill(PIN);
  await page.getByRole('button', { name: 'Unlock' }).click();
  await expect(page).toHaveURL(new RegExp(`/recipes/${recipe.id}$`));
  await expect(page.getByRole('link', { name: 'Edit' })).toBeVisible();
});

test('changing the PIN locks other devices', async ({ page, browser }) => {
  await unlockViaApi(page);
  const phone = await browser.newPage();
  await unlockViaApi(phone);

  await page.goto('/settings');
  await page.getByRole('button', { name: 'Change PIN' }).click();
  await page.getByLabel('Current PIN').fill(PIN);
  await page.getByLabel('New PIN').fill('1357');
  await page.getByRole('button', { name: 'Save new PIN' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'PIN changed.' })).toBeVisible();

  await phone.goto('/cupboard');
  await expect(phone).toHaveURL(/\/start\?next=%2Fcupboard$/);
  await phone.getByLabel('PIN').fill('1357');
  await phone.getByRole('button', { name: 'Unlock' }).click();
  await expect(phone.getByRole('heading', { level: 1, name: 'Cupboard' })).toBeVisible();
  await phone.close();
});

test('the session cookie is Secure, HttpOnly and SameSite=Lax', async ({ page, context }) => {
  await unlockViaApi(page);
  const session = (await context.cookies()).find((c) => c.name === 'recipes_session');
  expect(session).toMatchObject({ secure: true, httpOnly: true, sameSite: 'Lax' });
  await page.goto('/');
  await expect(page.getByRole('navigation', { name: 'Main' }).first()).toBeVisible();
  expect(await page.evaluate(() => document.cookie)).not.toContain('recipes_session');
});

test('unlocking works by keyboard alone', async ({ page, browser }) => {
  const other = await browser.newPage();
  await unlockViaApi(other);
  await other.close();

  await page.goto('/start');
  await expect(page.getByRole('heading', { level: 1, name: 'Recipes' })).toBeVisible();
  await page.keyboard.press('Tab');
  await expect(page.getByLabel('PIN')).toBeFocused();
  await page.keyboard.type(PIN);
  await page.keyboard.press('Enter');
  await expect(page.getByRole('navigation', { name: 'Main' }).first()).toBeVisible();
});
