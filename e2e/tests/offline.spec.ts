import type { Page } from '@playwright/test';
import { expect, test } from './fixtures';
import { apiPost, unlockViaApi } from './helpers';

const NO_SIGNAL = 'No signal. Your ticks are saved on this phone.';

test.beforeEach(async ({ page }) => {
  await unlockViaApi(page);
});

/** The service worker keeps the app's files; once it controls the page, the app opens with no network. */
async function openListAndWaitForServiceWorker(page: Page) {
  await page.goto('/list');
  await page.evaluate(async () => {
    await navigator.serviceWorker.ready;
    if (!navigator.serviceWorker.controller) {
      await new Promise((resolve) => navigator.serviceWorker.addEventListener('controllerchange', resolve, { once: true }));
    }
  });
}

/** Where the app says an ingredient was bought, from its help panel. */
async function bought(page: Page, ingredientId: string) {
  const help = await (await page.request.get(`/api/ingredients/${ingredientId}/help`)).json();
  return help.bought as { shopName: string; times: number }[];
}

test('with the network off the list opens and ticks; on reconnecting each tick applies once', async ({ page, context }) => {
  const added = await apiPost(page, '/api/list/items', { text: 'kitchen roll' });
  const roll: string = added.items[0].ingredientId;
  await apiPost(page, '/api/list/items', { text: 'bin bags' });
  await openListAndWaitForServiceWorker(page);
  await expect(page.getByRole('checkbox', { name: /Kitchen roll/ })).toBeVisible();

  await context.setOffline(true);
  await page.reload();
  await expect(page.getByText(NO_SIGNAL)).toBeVisible();
  await expect(page.getByText('2 things left')).toBeVisible();

  await page.getByRole('group', { name: 'Shopping at' }).getByRole('button', { name: 'Tesco' }).click();
  await page.getByRole('checkbox', { name: /Kitchen roll/ }).click();
  await expect(page.getByRole('checkbox', { name: /Kitchen roll/ })).toHaveAttribute('aria-checked', 'true');
  await expect(page.getByText('1 thing left')).toBeVisible();

  // Still saved after the app is closed and opened again with no signal.
  await page.reload();
  await expect(page.getByRole('checkbox', { name: /Kitchen roll/ })).toHaveAttribute('aria-checked', 'true');

  // Back online, the first send reaches the server but its answer is lost, so the phone sends it again.
  let attempts = 0;
  await page.route('**/api/list/changes', async (route) => {
    attempts += 1;
    if (attempts === 1) {
      await route.fetch();
      await route.abort('internetdisconnected');
    } else {
      await route.continue();
    }
  });
  await context.setOffline(false);
  await page.evaluate(() => window.dispatchEvent(new Event('online')));
  await expect.poll(() => attempts).toBeGreaterThanOrEqual(1);
  await page.evaluate(() => window.dispatchEvent(new Event('online')));
  await expect(page.getByText(NO_SIGNAL)).toBeHidden();
  expect(attempts).toBeGreaterThanOrEqual(2);

  expect(await bought(page, roll)).toEqual([expect.objectContaining({ shopName: 'Tesco', times: 1 })]);
  await page.reload();
  await expect(page.getByRole('checkbox', { name: /Kitchen roll/ })).toHaveAttribute('aria-checked', 'true');
  await expect(page.getByRole('checkbox', { name: /Bin bags/ })).toHaveAttribute('aria-checked', 'false');
});
