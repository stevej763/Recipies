import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { describe, expect, it } from 'vitest';
import { routes } from './router';

function renderAt(path: string) {
  const router = createMemoryRouter(routes, { initialEntries: [path] });
  render(<RouterProvider router={router} />);
  return router;
}

describe('AppShell', () => {
  it('has the three main places', () => {
    renderAt('/');
    const [side] = screen.getAllByRole('navigation', { name: 'Main' });
    for (const name of ['Recipes', 'Shopping list', 'Cupboard', 'Settings']) {
      expect(within(side!).getByRole('link', { name })).toBeInTheDocument();
    }
  });

  it('marks the current place and moves between them', async () => {
    const router = renderAt('/');
    const [side] = screen.getAllByRole('navigation', { name: 'Main' });
    expect(within(side!).getByRole('link', { name: 'Recipes' })).toHaveAttribute('aria-current', 'page');

    await userEvent.click(within(side!).getByRole('link', { name: 'Cupboard' }));
    expect(router.state.location.pathname).toBe('/cupboard');
    expect(screen.getByRole('heading', { level: 1, name: 'Cupboard' })).toBeInTheDocument();
    expect(within(side!).getByRole('link', { name: 'Recipes' })).not.toHaveAttribute('aria-current');
  });
});
