import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fakeApi, unlocked } from '../../test/fakeApi';
import { renderApp } from '../../test/render';
import type { Recipe } from '../recipe/api';
import type { Cook } from './api';

const cook = (id: string, cookedOn: string, extra: Partial<Cook> = {}): Cook => ({ id, cookedOn, photos: [], swaps: [], ...extra });

const recipe = (extra: Partial<Recipe> = {}): Recipe => ({
  id: 'traybake',
  title: 'Gochujang chicken traybake',
  servings: 4,
  cookMinutes: 50,
  version: 1,
  tags: [],
  ingredients: [],
  steps: ['Roast for 35 minutes.'],
  timesMade: 0,
  cooks: [],
  coverPicked: false,
  toBuy: 0,
  onList: false,
  ...extra,
});

const made = recipe({
  timesMade: 2,
  lastMadeOn: '2026-12-02',
  cooks: [
    cook('c2', '2026-12-02', {
      makeAgain: 'favourite',
      nextTimeNote: 'Cut the sweet potato smaller.',
      photos: [{ id: 'p1', width: 800, height: 600 }],
    }),
    cook('c1', '2026-11-09', { makeAgain: 'good', nextTimeNote: 'A bit salty. Less soy next time.' }),
  ],
  nextTime: { note: 'Cut the sweet potato smaller.', cookedOn: '2026-12-02' },
  coverPhotoId: 'p1',
});

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] });
  vi.setSystemTime(new Date(2026, 11, 29, 21, 30));
});

afterEach(() => {
  vi.useRealTimers();
});

describe('Cooking log', () => {
  it('“I made this” saves today in one tap, moves the recipe to made and offers a photo', async () => {
    let current = recipe();
    const calls = fakeApi({
      ...unlocked,
      'GET /api/recipes/traybake': () => ({ status: 200, body: current }),
      'POST /api/recipes/traybake/cooks': () => {
        current = recipe({ timesMade: 1, lastMadeOn: '2026-12-29', cooks: [cook('c9', '2026-12-29')] });
        return { status: 201, body: current.cooks[0] };
      },
    });
    const { router } = renderApp('/recipes/traybake');
    expect(await screen.findByText('50 min. Not made yet')).toBeInTheDocument();
    expect(
      screen.getByText('Not yet. Press “I made this” after you cook it, then add a photo if you like.'),
    ).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'More portions' }));
    await userEvent.click(screen.getByRole('button', { name: 'I made this' }));

    expect(calls.find((c) => c.key === 'POST /api/recipes/traybake/cooks')?.body).toEqual({
      cookedOn: '2026-12-29',
      servings: 5,
    });
    const message = await screen.findByRole('status');
    await waitFor(() => expect(message).toHaveTextContent('Saved for today.'));
    expect(await screen.findByText('50 min. Made once, last on 29 Dec')).toBeInTheDocument();
    const log = screen.getByRole('region', { name: 'Times you’ve made it' });
    expect(within(log).getByRole('link', { name: '29 Dec' })).toHaveAttribute('href', '/recipes/traybake/cooks/c9');

    await userEvent.click(within(message).getByRole('button', { name: 'Add a photo' }));
    expect(router.state.location.pathname).toBe('/recipes/traybake/cooks/c9');
    expect(await screen.findByRole('heading', { level: 1, name: 'How did it go?' })).toBeInTheDocument();
    expect(
      screen.getByText('Gochujang chicken traybake, 29 Dec. Already saved. Add anything you want to remember.'),
    ).toBeInTheDocument();
  });

  it('shows the latest note at the top of the recipe, and each time it was made', async () => {
    fakeApi({ ...unlocked, 'GET /api/recipes/traybake': { status: 200, body: made } });
    renderApp('/recipes/traybake');

    const note = await screen.findByRole('region', { name: 'Next time' });
    expect(note).toHaveTextContent('Cut the sweet potato smaller.');
    expect(note).toHaveTextContent('From 2 Dec');
    expect(screen.getByText('50 min. Made twice, last on 2 Dec')).toBeInTheDocument();

    const entries = within(screen.getByRole('region', { name: 'Times you’ve made it' })).getAllByRole('listitem');
    expect(entries.map((e) => e.textContent)).toEqual([
      '2 Dec FavouriteCut the sweet potato smaller.',
      'Add photo9 Nov GoodA bit salty. Less soy next time.',
    ]);
    expect(within(entries[1]!).getByRole('link', { name: 'Add photo for 9 Nov' })).toHaveAttribute(
      'href',
      '/recipes/traybake/cooks/c1',
    );
    // The newest dish photo is the cover.
    expect(document.querySelector('.recipe-picture')).toHaveAttribute('src', '/api/photos/p1');
  });

  it('saves “make it again”, a note and a changed date', async () => {
    const calls = fakeApi({
      ...unlocked,
      'GET /api/recipes/traybake': { status: 200, body: made },
      'PATCH /api/cooks/c1': { status: 200, body: made.cooks[1] },
    });
    const { router } = renderApp('/recipes/traybake/cooks/c1');
    expect(await screen.findByRole('heading', { level: 1, name: 'How did it go?' })).toBeInTheDocument();

    const again = screen.getByRole('group', { name: 'Would you make it again?' });
    expect(within(again).getByRole('button', { name: 'Good' })).toHaveAttribute('aria-pressed', 'true');
    await userEvent.click(within(again).getByRole('button', { name: 'Not again' }));
    expect(within(again).getByRole('button', { name: 'Good' })).toHaveAttribute('aria-pressed', 'false');

    const note = screen.getByRole('textbox', { name: 'Note for next time' });
    await userEvent.clear(note);
    await userEvent.type(note, 'Half the soy. ');
    const date = screen.getByLabelText('When you made it');
    await userEvent.clear(date);
    await userEvent.type(date, '2026-11-10');
    await userEvent.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(router.state.location.pathname).toBe('/recipes/traybake'));
    expect(calls.find((c) => c.key === 'PATCH /api/cooks/c1')?.body).toEqual({
      cookedOn: '2026-11-10',
      makeAgain: 'not_again',
      nextTimeNote: 'Half the soy.',
    });
    expect(await screen.findByRole('status')).toHaveTextContent('Saved.');
  });

  it('tapping the chosen answer again clears it, and an emptied note is cleared', async () => {
    const calls = fakeApi({
      ...unlocked,
      'GET /api/recipes/traybake': { status: 200, body: made },
      'PATCH /api/cooks/c1': { status: 200, body: made.cooks[1] },
    });
    renderApp('/recipes/traybake/cooks/c1');
    await userEvent.click(await screen.findByRole('button', { name: 'Good' }));
    await userEvent.clear(screen.getByRole('textbox', { name: 'Note for next time' }));
    await userEvent.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(calls.find((c) => c.key === 'PATCH /api/cooks/c1')?.body).toEqual({ cookedOn: '2026-11-09' }));
  });

  it('uploads a photo, and keeps the cook when the upload fails', async () => {
    let fail = true;
    const sent: unknown[] = [];
    const calls = fakeApi({
      ...unlocked,
      'GET /api/recipes/traybake': { status: 200, body: made },
      'POST /api/cooks/c1/photos': (init) => {
        sent.push(init.body);
        if (fail) return { status: 500, body: { detail: 'Something went wrong.' } };
        return { status: 201, body: { id: 'p2', width: 100, height: 100 } };
      },
    });
    renderApp('/recipes/traybake/cooks/c1');
    const photo = new File(['not really a jpeg'], 'IMG_0042.jpg', { type: 'image/jpeg' });
    await userEvent.upload(await screen.findByLabelText('Add a photo'), photo);

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Photo didn’t upload. Try again.');
    expect(calls.filter((c) => c.key.startsWith('DELETE'))).toEqual([]);

    fail = false;
    await userEvent.click(within(alert).getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(screen.queryByRole('alert')).not.toBeInTheDocument());
    expect(await screen.findByRole('status')).toHaveTextContent('Photo added.');
    expect(sent).toHaveLength(2);
    const form = sent[1] as FormData;
    expect(form).toBeInstanceOf(FormData);
    expect(form.get('file')).toBeInstanceOf(Blob);
    // The browser sets the multipart type and its boundary itself.
    expect(calls.find((c) => c.key === 'POST /api/cooks/c1/photos')?.headers).not.toHaveProperty('Content-Type');
  });

  it('refuses a photo over 10 MB without sending it', async () => {
    const calls = fakeApi({ ...unlocked, 'GET /api/recipes/traybake': { status: 200, body: made } });
    renderApp('/recipes/traybake/cooks/c1');
    const huge = new File([new Uint8Array(11 * 1024 * 1024)], 'huge.jpg', { type: 'image/jpeg' });
    await userEvent.upload(await screen.findByLabelText('Add a photo'), huge);
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('That photo is over 10 MB. Try a smaller one.');
    expect(within(alert).queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument();
    expect(calls.some((c) => c.key.includes('/photos'))).toBe(false);
  });

  it('picks a cover and removes a photo', async () => {
    const calls = fakeApi({
      ...unlocked,
      'GET /api/recipes/traybake': {
        status: 200,
        body: {
          ...made,
          cooks: [
            { ...made.cooks[0], photos: [{ id: 'p3', width: 80, height: 60 }, ...made.cooks[0]!.photos] },
            made.cooks[1],
          ],
          coverPhotoId: 'p3',
        },
      },
      'PUT /api/recipes/traybake/cover': { status: 200, body: made },
      'DELETE /api/photos/p3': { status: 204 },
    });
    renderApp('/recipes/traybake/cooks/c2');
    const photos = within(await screen.findByRole('list', { name: 'Your photos' })).getAllByRole('listitem');
    expect(within(photos[0]!).getByText('Cover photo')).toBeInTheDocument();

    await userEvent.click(within(photos[1]!).getByRole('button', { name: 'Use as cover' }));
    await waitFor(() =>
      expect(calls.find((c) => c.key === 'PUT /api/recipes/traybake/cover')?.body).toEqual({ photoId: 'p1' }),
    );

    await userEvent.click(within(photos[0]!).getByRole('button', { name: 'Remove this photo' }));
    await waitFor(() => expect(calls.some((c) => c.key === 'DELETE /api/photos/p3')).toBe(true));
  });

  it('removes a time from the log after asking', async () => {
    const calls = fakeApi({
      ...unlocked,
      'GET /api/recipes/traybake': { status: 200, body: made },
      'DELETE /api/cooks/c2': { status: 204 },
    });
    const { router } = renderApp('/recipes/traybake/cooks/c2');
    await userEvent.click(await screen.findByRole('button', { name: 'Remove from your log' }));
    const asking = screen.getByRole('group', { name: 'Remove from your log' });
    expect(asking).toHaveTextContent('Remove this time and its photos? This can’t be undone.');
    await userEvent.click(within(asking).getByRole('button', { name: 'Keep it' }));
    expect(calls.some((c) => c.key.startsWith('DELETE'))).toBe(false);

    await userEvent.click(screen.getByRole('button', { name: 'Remove from your log' }));
    await userEvent.click(screen.getByRole('button', { name: 'Remove' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/recipes/traybake'));
    expect(await screen.findByRole('status')).toHaveTextContent('Removed from your log.');
  });

  it('says when a time isn’t in the log', async () => {
    fakeApi({ ...unlocked, 'GET /api/recipes/traybake': { status: 200, body: made } });
    renderApp('/recipes/traybake/cooks/gone');
    expect(await screen.findByRole('heading', { level: 1, name: 'Not in your log' })).toBeInTheDocument();
  });
});
