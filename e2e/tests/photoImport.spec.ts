import type { Page } from '@playwright/test';
import { expect, test } from './fixtures';
import { recipePage, unlockViaApi } from './helpers';

test.beforeEach(async ({ page }) => {
  await unlockViaApi(page);
});

async function pickPhoto(page: Page) {
  const jpeg = await recipePage(page);
  await page.goto('/recipes/new');
  await page.getByLabel('Read from a photo').setInputFiles({ name: 'IMG_0042.jpg', mimeType: 'image/jpeg', buffer: jpeg });
  await expect(page.getByRole('heading', { level: 1, name: 'Mark the ingredients' })).toBeVisible();
}

const lines = (page: Page) => page.getByRole('group', { name: 'Ingredients' }).getByRole('textbox');

// The app here reads photos with its built-in fake AI reader (RECIPES_AI_FAKE in compose.dev.yaml), which
// gives the same made-up recipe for any photo. What matters is what the app does with the answer.
test('reads the whole photo, marking the fraction and the line the reader was unsure of', async ({ page, baseURL }) => {
  // The browser talks only to the app: the photo goes to the AI service from the server, not from here.
  const external: string[] = [];
  page.on('request', (r) => {
    const url = new URL(r.url());
    if (url.protocol.startsWith('http') && url.origin !== new URL(baseURL!).origin) external.push(r.url());
  });
  await pickPhoto(page);
  await expect(page.getByText('Reading sends the photo, and nothing else, to the AI service.')).toBeVisible();
  await page.getByRole('button', { name: 'Use the whole photo' }).click();

  await expect(page.getByRole('heading', { level: 1, name: 'Check the recipe' })).toBeVisible({ timeout: 30_000 });
  await expect(page.getByRole('img', { name: 'The photo you took of the recipe' })).toBeVisible();
  await expect(page.getByRole('textbox', { name: 'Name' })).toHaveValue('Halloumi & pepper traybake');
  await expect(page.getByRole('spinbutton', { name: 'Serves' })).toHaveValue('4');
  const read = await lines(page).evaluateAll((inputs) => inputs.map((i) => (i as HTMLInputElement).value));
  expect(read).toEqual(['2 blocks halloumi', '3 red peppers', '½ tsp dried oregano', '2 tbsp harlssa', '1 red onion']);
  for (const marked of ['oregano', 'harlssa']) {
    await expect(page.locator('.draft-line').filter({ has: page.locator(`input[value*="${marked}"]`) })).toContainText('Check this one');
  }
  await expect(page.getByText('Text from photos can have mistakes. 2 lines to check against your photo.')).toBeVisible();
  await expect(page.getByRole('textbox', { name: 'Method, one step per line' })).toHaveValue(/Roast for 30 minutes/);
  expect(external).toEqual([]);

  await page.getByRole('button', { name: 'Save recipe' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Halloumi & pepper traybake' })).toBeVisible();
  await expect(page.getByRole('link', { name: /Your photo of the recipe/ })).toBeVisible();
});

test('reads just the boxes drawn round the ingredients and the method', async ({ page }) => {
  await pickPhoto(page);
  const photo = page.getByRole('img', { name: 'The photo you took of the recipe' });
  await expect(photo).toBeVisible();
  const box = (await photo.boundingBox())!;
  const at = (x: number, y: number) => [box.x + (box.width * x) / 1200, box.y + (box.height * y) / 1500] as const;
  async function drag(from: readonly [number, number], to: readonly [number, number]) {
    await page.mouse.move(...from);
    await page.mouse.down();
    await page.mouse.move(...to, { steps: 5 });
    await page.mouse.up();
  }
  await drag(at(70, 300), at(560, 680));
  await expect(page.getByRole('heading', { level: 1, name: 'Now mark the method' })).toBeVisible();
  await drag(at(610, 300), at(1150, 680));
  await expect(page.getByRole('heading', { level: 1, name: 'Ready to read' })).toBeVisible();
  await page.getByRole('button', { name: 'Read the recipe' }).click();

  await expect(page.getByRole('heading', { level: 1, name: 'Check the recipe' })).toBeVisible({ timeout: 30_000 });
  await expect(lines(page)).toHaveCount(5);
  await expect(page.getByRole('textbox', { name: 'Name' })).toHaveValue('Halloumi & pepper traybake');
  await expect(page.getByRole('textbox', { name: 'Method, one step per line' })).toHaveValue(
    'Slice everything and toss with the harissa.\nRoast for 30 minutes.',
  );

  await page.getByRole('button', { name: 'Discard this draft' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Add a recipe' })).toBeVisible();
});
