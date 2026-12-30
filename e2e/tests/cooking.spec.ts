import type { Page } from '@playwright/test';
import { expect, test } from './fixtures';
import { apiPost, apiUpload, unlockViaApi } from './helpers';

const CAMERA = 'SecretPhone';

test.beforeEach(async ({ page }) => {
  await unlockViaApi(page);
});

/** A JPEG drawn by the browser, red on the left and blue on the right. */
async function plainJpeg(page: Page, width: number, height: number): Promise<Buffer> {
  const dataUrl = await page.evaluate(
    ([w, h]) => {
      const canvas = document.createElement('canvas');
      canvas.width = w!;
      canvas.height = h!;
      const g = canvas.getContext('2d')!;
      g.fillStyle = '#ff0000';
      g.fillRect(0, 0, w! / 2, h!);
      g.fillStyle = '#0000ff';
      g.fillRect(w! / 2, 0, w! / 2, h!);
      return canvas.toDataURL('image/jpeg', 0.9);
    },
    [width, height],
  );
  return Buffer.from(dataUrl.split(',')[1]!, 'base64');
}

/** Adds the EXIF a phone writes: the camera's name, a GPS position and an orientation. */
function withPhoneExif(jpeg: Buffer, orientation: number): Buffer {
  const make = Buffer.from(`${CAMERA}\0`, 'ascii');
  const tiff = Buffer.alloc(68 + make.length);
  tiff.write('MM', 0, 'ascii');
  tiff.writeUInt16BE(42, 2);
  tiff.writeUInt32BE(8, 4);
  tiff.writeUInt16BE(3, 8); // IFD0: three entries
  // Each entry: tag, type, count, value or offset.
  const entry = (at: number, tag: number, type: number, count: number) => {
    tiff.writeUInt16BE(tag, at);
    tiff.writeUInt16BE(type, at + 2);
    tiff.writeUInt32BE(count, at + 4);
  };
  entry(10, 0x010f, 2, make.length); // Make
  tiff.writeUInt32BE(68, 18);
  entry(22, 0x0112, 3, 1); // Orientation
  tiff.writeUInt16BE(orientation, 30);
  entry(34, 0x8825, 4, 1); // GPS IFD
  tiff.writeUInt32BE(50, 42);
  tiff.writeUInt32BE(0, 46);
  tiff.writeUInt16BE(1, 50); // GPS IFD: GPSLatitudeRef "N"
  entry(52, 0x0001, 2, 2);
  tiff.write('N\0', 60, 'ascii');
  tiff.writeUInt32BE(0, 64);
  make.copy(tiff, 68);
  const segment = Buffer.alloc(4 + 6 + tiff.length);
  segment.writeUInt16BE(0xffe1, 0);
  segment.writeUInt16BE(2 + 6 + tiff.length, 2);
  segment.write('Exif\0\0', 4, 'binary');
  tiff.copy(segment, 10);
  return Buffer.concat([jpeg.subarray(0, 2), segment, jpeg.subarray(2)]);
}

function shortDate(date: Date) {
  return new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short' }).format(date).replace('Sept', 'Sep');
}

test('I made this moves a recipe to Made, then a photo, verdict and note can be added', async ({ page }) => {
  const recipe = await apiPost(page, '/api/recipes', {
    title: 'Gochujang chicken traybake',
    servings: 4,
    cookMinutes: 50,
    steps: ['Roast for 35 minutes.'],
  });
  await page.goto(`/recipes/${recipe.id}`);
  await expect(page.getByText('50 min. Not made yet')).toBeVisible();

  await page.getByRole('button', { name: 'I made this' }).click();
  const message = page.getByRole('status').filter({ hasText: 'Saved for today.' });
  await expect(message).toBeVisible();
  await expect(page.getByText(`50 min. Made once, last on ${shortDate(new Date())}`)).toBeVisible();

  await message.getByRole('button', { name: 'Add a photo' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'How did it go?' })).toBeVisible();

  const phone = withPhoneExif(await plainJpeg(page, 800, 600), 6);
  await page.getByLabel('Add a photo').setInputFiles({ name: 'IMG_0042.jpg', mimeType: 'image/jpeg', buffer: phone });
  await expect(page.getByRole('status').filter({ hasText: 'Photo added.' })).toBeVisible();
  const photo = page.getByRole('list', { name: 'Your photos' }).getByRole('img');
  await expect(photo).toBeVisible();
  // The browser turns it upright before sending.
  await expect.poll(() => photo.evaluate((img: HTMLImageElement) => img.naturalHeight > img.naturalWidth)).toBe(true);
  const served = await page.request.get((await photo.getAttribute('src'))!);
  expect(served.headers()['content-type']).toBe('image/jpeg');
  const bytes = (await served.body()).toString('latin1');
  expect(bytes).not.toContain('Exif');
  expect(bytes).not.toContain(CAMERA);

  const again = page.getByRole('group', { name: 'Would you make it again?' });
  await again.getByRole('button', { name: 'Favourite' }).click();
  await expect(again.getByRole('button', { name: 'Favourite' })).toHaveAttribute('aria-pressed', 'true');
  await page.getByRole('textbox', { name: 'Note for next time' }).fill('Cut the sweet potato smaller.');
  await page.getByRole('button', { name: 'Save' }).click();

  await expect(page.getByRole('heading', { level: 1, name: 'Gochujang chicken traybake' })).toBeVisible();
  await expect(page.getByRole('status').filter({ hasText: 'Saved.' })).toBeVisible();
  const nextTime = page.getByRole('region', { name: 'Next time' });
  await expect(nextTime).toContainText('Cut the sweet potato smaller.');
  const log = page.getByRole('region', { name: 'Times you’ve made it' });
  await expect(log.getByRole('listitem')).toHaveCount(1);
  await expect(log.getByRole('listitem')).toContainText('Favourite');
  await expect(log.getByRole('listitem')).toContainText('Cut the sweet potato smaller.');
  // The photo is now the cover.
  await expect(page.locator('.recipe-picture')).toHaveAttribute('src', /^\/api\/photos\//);

  await page.getByRole('link', { name: 'All recipes' }).click();
  await page.getByRole('group', { name: 'Show' }).getByRole('button', { name: 'Made', exact: true }).click();
  const cards = page.getByRole('list', { name: 'Recipes' }).getByRole('link');
  await expect(cards).toHaveCount(1);
  await expect(cards).toContainText('Gochujang chicken traybake');
  await expect(cards.locator('img')).toHaveAttribute('src', /\?size=small$/);
  await page.getByRole('group', { name: 'Show' }).getByRole('button', { name: 'Not made' }).click();
  await expect(page.getByText('Nothing matches. Try another word, or add it as a new recipe.')).toBeVisible();
});

test('a photo sent straight to the server is stored without its location', async ({ page }) => {
  const recipe = await apiPost(page, '/api/recipes', { title: 'Mapo tofu' });
  const cook = await apiPost(page, `/api/recipes/${recipe.id}/cooks`, {});
  const phone = withPhoneExif(await plainJpeg(page, 400, 300), 6);
  expect(phone.toString('latin1')).toContain(CAMERA);

  const uploaded = await apiUpload(page, `/api/cooks/${cook.id}/photos`, {
    name: 'IMG_0042.jpg',
    mimeType: 'image/jpeg',
    buffer: phone,
  });
  expect(uploaded.status()).toBe(201);
  const photo = await uploaded.json();
  expect([photo.width, photo.height]).toEqual([300, 400]);

  for (const size of ['', '?size=small']) {
    const served = await page.request.get(`/api/photos/${photo.id}${size}`);
    expect(served.status()).toBe(200);
    const bytes = (await served.body()).toString('latin1');
    expect(bytes).not.toContain('Exif');
    expect(bytes).not.toContain(CAMERA);
  }
});

test('the date of a cook can be changed, and a cook removed', async ({ page }) => {
  const recipe = await apiPost(page, '/api/recipes', { title: 'Shepherd’s pie' });
  const cook = await apiPost(page, `/api/recipes/${recipe.id}/cooks`, { cookedOn: '2026-11-23' });
  await page.goto(`/recipes/${recipe.id}/cooks/${cook.id}`);
  await page.getByLabel('When you made it').fill('2026-11-20');
  await page.getByRole('button', { name: 'Save' }).click();
  const log = page.getByRole('region', { name: 'Times you’ve made it' });
  await expect(log.getByRole('link', { name: '20 Nov', exact: true })).toBeVisible();

  await log.getByRole('link', { name: '20 Nov', exact: true }).click();
  await page.getByRole('button', { name: 'Remove from your log' }).click();
  await page.getByRole('button', { name: 'Remove', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Removed from your log.' })).toBeVisible();
  await expect(page.getByText('Not made yet')).toBeVisible();
});
