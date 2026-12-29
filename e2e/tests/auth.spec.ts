import { expect, test } from '@playwright/test';
import { newEmail, PASSWORD, signUpViaApi } from './helpers';

test('create an account, sign out and sign back in', async ({ page }) => {
  const email = newEmail();
  await page.goto('/');
  await expect(page).toHaveURL(/\/signin$/);
  await expect(page.getByRole('heading', { name: 'Sign in to your recipes' })).toBeVisible();

  await page.getByRole('link', { name: 'Create an account' }).click();
  await page.getByLabel('Your name').fill('Steve');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Create account' }).click();
  await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible();
  await expect(page).toHaveURL(/\/$/);

  await page.goto('/settings');
  await expect(page.getByText(`Signed in as ${email}`)).toBeVisible();
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page).toHaveURL(/\/signin$/);

  await page.goto('/cupboard');
  await expect(page).toHaveURL(/\/signin\?next=%2Fcupboard$/);
  await page.getByLabel('Email').fill(email.toUpperCase());
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Cupboard' })).toBeVisible();
});

test('a wrong password is refused', async ({ page, browser }) => {
  const email = newEmail();
  const other = await browser.newPage();
  await signUpViaApi(other, email);
  await other.close();

  await page.goto('/signin');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill('not the right one');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('alert')).toHaveText('That email and password don’t match. Try again.');
  await expect(page).toHaveURL(/\/signin$/);
});

test('a short password gets a message beside the field', async ({ page }) => {
  await page.goto('/signup');
  await page.getByLabel('Email').fill(newEmail());
  await page.getByLabel('Password').fill('short');
  await page.getByRole('button', { name: 'Create account' }).click();
  const password = page.getByLabel('Password');
  await expect(password).toHaveAttribute('aria-invalid', 'true');
  await expect(page.getByText('Use at least 12 characters.')).toBeVisible();
  await expect(password).toBeFocused();
});

test('change the password in settings', async ({ page, browser }) => {
  const email = await signUpViaApi(page);
  await page.goto('/settings');
  await page.getByRole('button', { name: 'Change password' }).click();
  await page.getByLabel('Current password').fill(PASSWORD);
  await page.getByLabel('New password').fill('a brand new password');
  await page.getByRole('button', { name: 'Save new password' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Password changed.' })).toBeVisible();

  const fresh = await browser.newPage();
  await fresh.goto('/signin');
  await fresh.getByLabel('Email').fill(email);
  await fresh.getByLabel('Password').fill('a brand new password');
  await fresh.getByRole('button', { name: 'Sign in' }).click();
  await expect(fresh.getByRole('navigation', { name: 'Main' })).toBeVisible();
  await fresh.close();
});

test('the session cookie is Secure, HttpOnly and SameSite=Lax', async ({ page, context }) => {
  await signUpViaApi(page);
  const session = (await context.cookies()).find((c) => c.name === 'recipes_session');
  expect(session).toMatchObject({ secure: true, httpOnly: true, sameSite: 'Lax' });
  await page.goto('/');
  await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible();
  expect(await page.evaluate(() => document.cookie)).not.toContain('recipes_session');
});

test('sign in works by keyboard alone', async ({ page, browser }) => {
  const email = newEmail();
  const other = await browser.newPage();
  await signUpViaApi(other, email);
  await other.close();

  await page.goto('/signin');
  await page.keyboard.press('Tab');
  await expect(page.getByLabel('Email')).toBeFocused();
  await page.keyboard.type(email);
  await page.keyboard.press('Tab');
  await page.keyboard.type(PASSWORD);
  await page.keyboard.press('Enter');
  await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible();
});
