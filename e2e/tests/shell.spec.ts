import { expect, test } from '@playwright/test';
import { signUpViaApi } from './helpers';

test.beforeEach(async ({ page }) => {
  await signUpViaApi(page);
});

test('the API is up and connected to the database', async ({ request }) => {
  const res = await request.get('/api/health');
  expect(res.ok()).toBe(true);
  expect((await res.json()).status).toBe('UP');
});

test('main navigation fits the width', async ({ page }, testInfo) => {
  await page.goto('/');
  const nav = page.getByRole('navigation', { name: 'Main' });
  await expect(nav).toHaveCount(1); // the other layout's nav is hidden, not just moved

  const box = (await nav.boundingBox())!;
  const viewport = page.viewportSize()!;
  if (testInfo.project.name === 'phone') {
    expect(box.y + box.height).toBeCloseTo(viewport.height, 0);
    await expect(nav.getByRole('link', { name: 'List' })).toBeVisible();
    await expect(page.getByRole('heading', { level: 1, name: 'Recipes', exact: true })).toBeVisible();
  } else {
    expect(box.x).toBe(0);
    expect(box.width).toBe(testInfo.project.name === 'tablet' ? 104 : 224);
    await expect(nav.getByRole('link', { name: 'Shopping list' })).toHaveText(
      testInfo.project.name === 'tablet' ? 'List' : 'Shopping list',
      { useInnerText: true },
    );
    await expect(nav.getByRole('link', { name: 'Settings' })).toBeVisible();
    await expect(page.getByRole('heading', { level: 1, name: 'What are you cooking?' })).toBeVisible();
  }
});

test('each place opens by touch or click, and by its own address', async ({ page }) => {
  await page.goto('/');
  const nav = page.getByRole('navigation', { name: 'Main' });
  await nav.getByRole('link', { name: /^(List|Shopping list)$/ }).click();
  await expect(page).toHaveURL(/\/list$/);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Shopping list');

  await page.goto('/cupboard');
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Cupboard');
  await expect(nav.getByRole('link', { name: 'Cupboard' })).toHaveAttribute('aria-current', 'page');
});

test('the navigation works by keyboard', async ({ page }) => {
  await page.goto('/');
  const cupboard = page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Cupboard' });
  for (let i = 0; i < 20 && !(await cupboard.evaluate((el) => el === document.activeElement)); i++) {
    await page.keyboard.press('Tab');
  }
  await expect(cupboard).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/cupboard$/);
});

test('the fonts are served by the app', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('heading', { level: 1 }).first()).toBeVisible();
  await page.evaluate(() => document.fonts.ready);
  const loaded = await page.evaluate(() => [...document.fonts].filter((f) => f.status === 'loaded').map((f) => f.family));
  expect(loaded.join(',')).toContain('Newsreader');
  expect(loaded.join(',')).toContain('Source Sans 3');
});
