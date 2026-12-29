import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { fakeApi, signedIn } from '../test/fakeApi';

const api = { ...signedIn, 'GET /api/recipes': { status: 200, body: [] } };
import { renderApp } from '../test/render';

describe('AppShell', () => {
  it('has the three main places', async () => {
    fakeApi(api);
    renderApp('/');
    const [side] = await screen.findAllByRole('navigation', { name: 'Main' });
    for (const name of ['Recipes', 'Shopping list', 'Cupboard', 'Settings']) {
      expect(within(side!).getByRole('link', { name })).toBeInTheDocument();
    }
  });

  it('marks the current place and moves between them', async () => {
    fakeApi(api);
    const { router } = renderApp('/');
    const [side] = await screen.findAllByRole('navigation', { name: 'Main' });
    expect(within(side!).getByRole('link', { name: 'Recipes' })).toHaveAttribute('aria-current', 'page');

    await userEvent.click(within(side!).getByRole('link', { name: 'Cupboard' }));
    expect(router.state.location.pathname).toBe('/cupboard');
    expect(screen.getByRole('heading', { level: 1, name: 'Cupboard' })).toBeInTheDocument();
    expect(within(side!).getByRole('link', { name: 'Recipes' })).not.toHaveAttribute('aria-current');
  });

  it('keeps Recipes current on a recipe’s own pages', async () => {
    fakeApi({ ...api, 'GET /api/recipes/abc': { status: 404, body: { detail: 'Not found.' } } });
    renderApp('/recipes/abc');
    const [side] = await screen.findAllByRole('navigation', { name: 'Main' });
    expect(within(side!).getByRole('link', { name: 'Recipes' })).toHaveAttribute('aria-current', 'page');
  });
});
