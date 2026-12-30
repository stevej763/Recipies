import type { APIRequestContext } from '@playwright/test';
import { expect, test } from './fixtures';

// Milestone 12: the app can be added to the home screen on Android and iPhone and opens in its own window.
// Chrome's own installability check covers Android. iPhone has no such check, so the tags Safari reads are
// tested instead; the real install on each phone is still done by hand (README, "Install on a phone").

/** Width and height from a PNG's header. */
async function pngSize(request: APIRequestContext, path: string) {
  const res = await request.get(path);
  expect(res.status(), path).toBe(200);
  expect(res.headers()['content-type'], path).toBe('image/png');
  const png = await res.body();
  return [png.readUInt32BE(16), png.readUInt32BE(20)];
}

test('the manifest and icons are served before unlocking', async ({ request }) => {
  const res = await request.get('/manifest.webmanifest');
  expect(res.status()).toBe(200);
  expect(res.headers()['content-type']).toMatch(/^application\/manifest\+json/);
  const manifest = await res.json();
  expect(manifest).toMatchObject({
    name: 'Recipes',
    short_name: 'Recipes',
    start_url: '/',
    scope: '/',
    display: 'standalone',
    background_color: '#FFFFFF',
  });

  for (const purpose of ['any', 'maskable']) {
    const sizes = manifest.icons.filter((i: { purpose: string }) => i.purpose === purpose).map((i: { sizes: string }) => i.sizes);
    expect(sizes, purpose).toEqual(['192x192', '512x512']);
  }
  for (const icon of manifest.icons) {
    expect(await pngSize(request, icon.src)).toEqual(icon.sizes.split('x').map(Number));
  }
  expect(await pngSize(request, '/apple-touch-icon.png')).toEqual([180, 180]);
});

test('iPhone finds its icon and name in the page', async ({ page }) => {
  await page.goto('/start');
  await expect(page.locator('link[rel="manifest"]')).toHaveAttribute('href', '/manifest.webmanifest');
  await expect(page.locator('link[rel="apple-touch-icon"]')).toHaveAttribute('href', '/apple-touch-icon.png');
  await expect(page.locator('meta[name="apple-mobile-web-app-title"]')).toHaveAttribute('content', 'Recipes');
  // Lets the bottom tabs and cook mode reach past the home bar, which their CSS pads with the safe area.
  await expect(page.locator('meta[name="viewport"]')).toHaveAttribute('content', /viewport-fit=cover/);
});

test('Chrome finds nothing stopping the install', async ({ page, browserName }) => {
  test.skip(browserName !== 'chromium', 'uses Chrome DevTools');
  await page.goto('/start');
  // Chrome only offers the install once the service worker is running the page.
  await page.waitForFunction(() => navigator.serviceWorker.controller !== null);
  const cdp = await page.context().newCDPSession(page);
  const { installabilityErrors } = await cdp.send('Page.getInstallabilityErrors');
  expect(installabilityErrors).toEqual([]);
  const { url, errors } = await cdp.send('Page.getAppManifest');
  expect(url).toMatch(/\/manifest\.webmanifest$/);
  expect(errors).toEqual([]);
});
