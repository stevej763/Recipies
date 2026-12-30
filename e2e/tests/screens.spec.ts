import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page, type TestInfo } from '@playwright/test';
import { apiPatch, apiPost, recipePage, signUpViaApi } from './helpers';

// Milestone 12: every screen works at the phone, tablet and browser widths (one run per project in
// playwright.config.ts), with no serious accessibility failures. Each screen is checked with real content
// in it, because an empty page hides most problems.

const WCAG = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22a', 'wcag22aa'];

/** Fails on axe's serious and critical findings. Lesser ones are listed in the report, to look at by hand. */
async function check(page: Page, testInfo: TestInfo, screen: string) {
  await page.evaluate(() => document.fonts.ready);

  // Nothing may stick out sideways and make the whole page scroll.
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  expect(overflow, `${screen} is wider than the screen`).toBeLessThanOrEqual(0);

  // The design notes ask for every control to be at least 44 px each way (axe only asks for 24).
  const small = await page.evaluate(() =>
    [...document.querySelectorAll('a[href], button, input, select, textarea')]
      // A file or checkbox input hidden behind its styled label is reached through the label.
      .filter((el) => !el.classList.contains('visually-hidden'))
      .map((el) => {
        // A link stretched with ::after over its block (inset: 0) is as big as that block.
        const after = getComputedStyle(el, '::after');
        const stretched = after.content !== 'none' && after.position === 'absolute';
        const box = (stretched && el instanceof HTMLElement && el.offsetParent) || el;
        return [el, box.getBoundingClientRect()] as const;
      })
      .filter(([, r]) => r.width > 0 && r.height > 0 && (r.width < 44 || r.height < 44))
      .map(([el, r]) => {
        const name = (el.getAttribute('aria-label') ?? el.textContent ?? '').trim().slice(0, 40);
        return `${el.tagName.toLowerCase()} "${name}" is ${Math.round(r.width)} × ${Math.round(r.height)} px`;
      }),
  );
  expect(small, `${screen} has controls under 44 px`).toEqual([]);

  const results = await new AxeBuilder({ page }).withTags(WCAG).analyze();
  const describe = (v: (typeof results.violations)[number]) =>
    `${v.impact} ${v.id}: ${v.help}\n${v.nodes.map((n) => `    ${n.target.join(' ')}`).join('\n')}`;
  const serious = results.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
  for (const v of results.violations.filter((v) => !serious.includes(v))) {
    testInfo.annotations.push({ type: `axe ${screen}`, description: describe(v) });
  }
  expect(serious.map(describe), `${screen} has serious accessibility failures`).toEqual([]);
}

const heading = (page: Page, name: string | RegExp) => expect(page.getByRole('heading', { level: 1, name })).toBeVisible();

test('the signed-out screens', async ({ page }, testInfo) => {
  await page.goto('/signin');
  await heading(page, /Sign in/);
  await check(page, testInfo, 'sign in');

  await page.goto('/signup');
  await heading(page, /account/i);
  await check(page, testInfo, 'sign up');
});

test('every signed-in screen, with content', async ({ page }, testInfo) => {
  await signUpViaApi(page);

  await page.goto('/');
  await expect(page.getByText('Add your first recipe')).toBeVisible();
  await check(page, testInfo, 'no recipes yet');

  const recipe = await apiPost(page, '/api/recipes', {
    title: 'Gochujang chicken traybake',
    servings: 4,
    ingredients: ['8 chicken thighs', '600g sweet potatoes', '3 tbsp gochujang', '1 tbsp honey', 'a pinch of something odd'],
    steps: ['Heat the oven to 200°C. Mix the gochujang and honey.', 'Toss with the chicken and potatoes.', 'Roast for 35 minutes.'],
  });
  await apiPost(page, '/api/recipes', { title: 'Mapo tofu', servings: 2, ingredients: ['400g silken tofu'] });
  const cook = await apiPost(page, `/api/recipes/${recipe.id}/cooks`, { cookedOn: '2026-12-02' });
  await apiPatch(page, `/api/cooks/${cook.id}`, { cookedOn: '2026-12-02', nextTimeNote: 'Cut the sweet potato smaller.' });
  await apiPost(page, '/api/cupboard', { name: 'honey' });
  await apiPost(page, '/api/list/recipes', { recipeId: recipe.id });

  await page.goto('/');
  await expect(page.getByText('Gochujang chicken traybake').first()).toBeVisible();
  await check(page, testInfo, 'recipes');

  await page.goto(`/recipes/${recipe.id}`);
  await heading(page, 'Gochujang chicken traybake');
  await check(page, testInfo, 'recipe');

  await page.getByRole('button', { name: 'Find or swap' }).click();
  await expect(page.getByRole('dialog', { name: 'Gochujang' })).toBeVisible();
  await check(page, testInfo, 'ingredient help');
  await page.keyboard.press('Escape');

  await page.goto(`/recipes/${recipe.id}/edit`);
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await check(page, testInfo, 'edit recipe');

  await page.goto(`/recipes/${recipe.id}/cooks/${cook.id}`);
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await check(page, testInfo, 'cook log');

  await page.goto(`/recipes/${recipe.id}/cook`);
  await expect(page.getByText('Step 1 of 3')).toBeVisible();
  await check(page, testInfo, 'cook mode');
  await page.getByRole('button', { name: 'Ingredients' }).click();
  await expect(page.getByRole('dialog', { name: 'Ingredients' })).toBeVisible();
  await check(page, testInfo, 'cook mode ingredients');

  await page.goto('/recipes/new');
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await check(page, testInfo, 'add a recipe');

  const draft = await apiPost(page, '/api/imports/text', {
    text: 'Lemon pasta\n\n200g spaghetti\n1 lemon\n½ tsp chilli flakes\n\nBoil the pasta. Stir in the lemon.',
  });
  await page.goto(`/imports/${draft.id}`);
  await heading(page, /Check the recipe/);
  await check(page, testInfo, 'check the recipe');

  await page.goto('/recipes/new');
  await page.getByLabel('Read from a photo').setInputFiles({ name: 'page.jpg', mimeType: 'image/jpeg', buffer: await recipePage(page) });
  await heading(page, 'Mark the ingredients');
  await check(page, testInfo, 'mark the photo');

  await page.goto('/list');
  await heading(page, 'Shopping list');
  await expect(page.getByRole('checkbox').first()).toBeVisible();
  await check(page, testInfo, 'shopping list');

  await page.goto('/cupboard');
  await heading(page, 'Cupboard');
  await check(page, testInfo, 'cupboard');

  await page.goto('/settings');
  await heading(page, 'Settings');
  await check(page, testInfo, 'settings');
});
