import { expect, test } from '@playwright/test';
import { apiPatch, apiPost, signUpViaApi } from './helpers';

test.beforeEach(async ({ page }) => {
  await signUpViaApi(page);
});

test('cook mode shows each step with its scaled ingredients and the latest note, and keeps its place', async ({ page }) => {
  const recipe = await apiPost(page, '/api/recipes', {
    title: 'Gochujang chicken traybake',
    servings: 4,
    ingredients: ['8 chicken thighs', '600g sweet potatoes', '3 tbsp gochujang'],
    steps: [
      'Heat the oven to 200°C. Mix the gochujang.',
      'Cut the sweet potatoes into chunks. Toss with the chicken.',
      'Roast for 35 minutes.',
    ],
  });
  const earlier = await apiPost(page, `/api/recipes/${recipe.id}/cooks`, { cookedOn: '2026-12-02' });
  await apiPatch(page, `/api/cooks/${earlier.id}`, { cookedOn: '2026-12-02', nextTimeNote: 'Cut the sweet potato smaller.' });

  await page.goto(`/recipes/${recipe.id}`);
  await page.getByRole('button', { name: 'More portions' }).click();
  await page.getByRole('button', { name: 'More portions' }).click();
  await page.getByRole('link', { name: 'Start cooking' }).click();

  await expect(page.getByText('Step 1 of 3')).toBeVisible();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Heat the oven to 200°C. Mix the gochujang.');
  await expect(page.getByText('4½ tbsp gochujang')).toBeVisible();
  await expect(page.getByRole('region', { name: 'Next time' })).toContainText('Cut the sweet potato smaller.');
  await expect(page.getByRole('navigation', { name: 'Main' })).toHaveCount(0);

  // Every control is at least 72 px.
  for (const name of ['Back', 'Next step', 'Ingredients', 'Leave cook mode']) {
    const box = await page.getByRole('button', { name }).boundingBox();
    expect(box!.height, name).toBeGreaterThanOrEqual(72);
  }

  await page.getByRole('button', { name: 'Next step' }).click();
  await expect(page.getByText('12 chicken thighs, 900g sweet potatoes')).toBeVisible();

  // As if the phone closed the page while another app was in front.
  await page.reload();
  await expect(page.getByText('Step 2 of 3')).toBeVisible();

  await page.getByRole('button', { name: 'Ingredients' }).click();
  await expect(page.getByRole('dialog', { name: 'Ingredients' }).getByRole('listitem')).toHaveText([
    '12 chicken thighs',
    '900g sweet potatoes',
    '4½ tbsp gochujang',
  ]);
  await page.keyboard.press('Escape');

  await page.getByRole('button', { name: 'Next step' }).click();
  await page.getByRole('button', { name: 'Finish' }).click();
  await expect(page.getByRole('heading', { name: 'How did it go?' })).toBeVisible();
  await page.getByRole('link', { name: 'Back to recipe' }).click();
  await expect(page.getByText(/Made twice/)).toBeVisible();
});

test('cook mode asks to keep the screen on', async ({ page }) => {
  await page.addInitScript(() => {
    const calls: string[] = [];
    (window as unknown as { wakeCalls: string[] }).wakeCalls = calls;
    Object.defineProperty(navigator, 'wakeLock', {
      configurable: true,
      value: {
        request: async (type: string) => {
          calls.push(type);
          return { released: false, release: async () => {}, addEventListener() {} };
        },
      },
    });
  });
  const recipe = await apiPost(page, '/api/recipes', { title: 'Toast', steps: ['Toast the bread.'] });
  await page.goto(`/recipes/${recipe.id}/cook`);
  await expect(page.getByText('Step 1 of 1')).toBeVisible();
  await expect.poll(() => page.evaluate(() => (window as unknown as { wakeCalls: string[] }).wakeCalls)).toEqual(['screen']);
  await expect(page.getByText('Your screen may sleep while you cook.')).toHaveCount(0);
});
