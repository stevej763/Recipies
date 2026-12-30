import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { aiLimit, aiOff, aiOn, fakeApi, unlocked } from '../../test/fakeApi';
import { forgetPickedPhoto } from './pickedPhoto';
import { renderApp } from '../../test/render';
import type { ImportDraft } from './api';

const photo = { id: 'p1', width: 1000, height: 1400 };

const unread: ImportDraft = {
  id: 'd1',
  kind: 'photo',
  createdAt: '2026-12-30T12:00:00Z',
  recipe: { ingredients: [], steps: [] },
  photo,
  read: false,
};

const read = (extra: Partial<ImportDraft['recipe']> = {}): ImportDraft => ({
  ...unread,
  read: true,
  recipe: {
    title: 'Halloumi & pepper traybake',
    servings: 4,
    ingredients: [
      { text: '2 blocks halloumi', needsCheck: false },
      { text: 'l red onion', needsCheck: true },
      { text: '½ tsp dried oregano', needsCheck: true },
    ],
    steps: ['Slice everything and toss with the harissa.'],
    readBadly: false,
    ...extra,
  },
});

type Sent = { ingredients?: unknown; method?: { x: number; width: number } };
const sent = (calls: { key: string; body?: unknown }[], key: string) => calls.find((c) => c.key === key)?.body as Sent;

const list = { 'GET /api/list': { status: 200, body: { items: [], shops: [] } }, ...aiOn };

beforeEach(() => {
  forgetPickedPhoto();
  vi.stubGlobal('URL', Object.assign(URL, { createObjectURL: vi.fn(() => 'blob:photo'), revokeObjectURL: vi.fn() }));
  // The photo on the mark screen is 500 × 700 on the page.
  vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockReturnValue({
    left: 0, top: 0, width: 500, height: 700, right: 500, bottom: 700, x: 0, y: 0, toJSON: () => ({}),
  } as DOMRect);
});

async function pickAPhoto() {
  const { router } = renderApp('/recipes/new');
  const input = await screen.findByLabelText('Read from a photo');
  await userEvent.upload(input, new File(['jpeg'], 'IMG_0042.jpg', { type: 'image/jpeg' }));
  expect(await screen.findByRole('heading', { level: 1, name: 'Mark the ingredients' })).toBeInTheDocument();
  return router;
}

function drag(from: [number, number], to: [number, number]) {
  const area = screen.getByRole('img', { name: 'The photo you took of the recipe' }).parentElement!;
  fireEvent.pointerDown(area, { clientX: from[0], clientY: from[1], pointerId: 1 });
  fireEvent.pointerMove(area, { clientX: to[0], clientY: to[1], pointerId: 1 });
  fireEvent.pointerUp(area, { clientX: to[0], clientY: to[1], pointerId: 1 });
}

describe('Reading a recipe from a photo', () => {
  it('reads the whole photo, then shows it above the lines to check', async () => {
    const calls = fakeApi({
      ...unlocked,
      ...list,
      'POST /api/imports/photo': { status: 201, body: unread },
      'POST /api/imports/d1/read': { status: 200, body: read() },
      'POST /api/imports/d1/save': { status: 201, body: { id: 'r1' } },
      'GET /api/recipes/r1': { status: 404, body: { detail: 'Not found.' } },
    });
    const router = await pickAPhoto();
    // Nothing is sent until the user asks for it to be read.
    expect(calls.some((c) => c.key === 'POST /api/imports/photo')).toBe(false);

    await userEvent.click(screen.getByRole('button', { name: 'Use the whole photo' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Check the recipe' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/imports/d1');
    expect(calls.find((c) => c.key === 'POST /api/imports/d1/read')?.body).toEqual({});
    expect(screen.getByRole('img', { name: 'The photo you took of the recipe' })).toHaveAttribute('src', '/api/imports/d1/photo');
    expect(screen.getByText('Text from photos can have mistakes. 2 lines to check against your photo.')).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue('Halloumi & pepper traybake');

    const fraction = screen.getByRole('textbox', { name: 'Ingredient 3' });
    expect(fraction).toHaveAccessibleDescription('Check this one');
    const marked = fraction.closest('.draft-line') as HTMLElement;
    await userEvent.click(within(marked).getByRole('button', { name: 'It’s right' }));
    expect(screen.getByText('Text from photos can have mistakes. 1 line to check against your photo.')).toBeInTheDocument();

    await userEvent.clear(screen.getByRole('textbox', { name: 'Ingredient 2' }));
    await userEvent.type(screen.getByRole('textbox', { name: 'Ingredient 2' }), '1 red onion');
    await userEvent.click(within(screen.getByRole('textbox', { name: 'Ingredient 2' }).closest('.draft-line') as HTMLElement).getByRole('button', { name: 'It’s right' }));
    expect(screen.getByText('All lines checked.')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Save recipe' }));
    await waitFor(() => expect(calls.some((c) => c.key === 'POST /api/imports/d1/save')).toBe(true));
    expect(sent(calls, 'POST /api/imports/d1/save').ingredients).toEqual([
      '2 blocks halloumi',
      '1 red onion',
      '½ tsp dried oregano',
    ]);
  });

  it('reads one box round the ingredients, or two with the method', async () => {
    const calls = fakeApi({
      ...unlocked,
      ...list,
      'POST /api/imports/photo': { status: 201, body: unread },
      'POST /api/imports/d1/read': { status: 200, body: read() },
    });
    await pickAPhoto();
    expect(screen.queryByRole('button', { name: /Read/ })).not.toBeInTheDocument();

    drag([20, 140], [220, 420]);
    expect(screen.getByRole('heading', { level: 1, name: 'Now mark the method' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Read just the ingredients' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Use the whole photo' })).not.toBeInTheDocument();

    // A tap doesn't make a box.
    drag([300, 140], [302, 141]);
    expect(screen.getByRole('heading', { level: 1, name: 'Now mark the method' })).toBeInTheDocument();

    drag([260, 140], [480, 420]);
    expect(screen.getByRole('heading', { level: 1, name: 'Ready to read' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Undo last box' }));
    expect(screen.getByRole('heading', { level: 1, name: 'Now mark the method' })).toBeInTheDocument();
    drag([260, 140], [480, 420]);

    await userEvent.click(screen.getByRole('button', { name: 'Read the recipe' }));
    await screen.findByRole('heading', { level: 1, name: 'Check the recipe' });
    const body = sent(calls, 'POST /api/imports/d1/read');
    expect(body.ingredients).toEqual({ x: 0.04, y: 0.2, width: 0.4, height: 0.4 });
    expect(body.method?.x).toBeCloseTo(0.52);
    expect(body.method?.width).toBeCloseTo(0.44);
  });

  it('shows the photo while reading, and Cancel throws the draft away', async () => {
    let finishRead: () => void = () => {};
    const calls = fakeApi({
      ...unlocked,
      ...list,
      'POST /api/imports/photo': { status: 201, body: unread },
      'POST /api/imports/d1/read': { status: 200, body: read() },
      'DELETE /api/imports/d1': { status: 204 },
    });
    const fetchMock = vi.mocked(fetch);
    const real = fetchMock.getMockImplementation()!;
    fetchMock.mockImplementation(async (url, init) => {
      if (String(url).endsWith('/read')) await new Promise<void>((resolve) => (finishRead = resolve));
      return real(url as string, init);
    });
    const router = await pickAPhoto();
    await userEvent.click(screen.getByRole('button', { name: 'Use the whole photo' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Reading your photo' })).toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'The photo you took of the recipe' })).toBeInTheDocument();
    expect(screen.getAllByRole('status').some((s) => s.textContent === 'Reading your photo')).toBe(true);

    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(router.state.location.pathname).toBe('/recipes/new');
    await waitFor(() => expect(calls.some((c) => c.key === 'DELETE /api/imports/d1')).toBe(true));
    finishRead();
  });

  it('says so when the photo can’t be read, and tries again without sending it twice', async () => {
    let attempts = 0;
    const calls = fakeApi({
      ...unlocked,
      ...list,
      'POST /api/imports/photo': { status: 201, body: unread },
      'POST /api/imports/d1/read': () =>
        ++attempts === 1
          ? { status: 503, body: { detail: 'We couldn’t read the photo just now. Try again, or type the recipe in.' } }
          : { status: 200, body: read() },
    });
    await pickAPhoto();
    await userEvent.click(screen.getByRole('button', { name: 'Use the whole photo' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('We couldn’t read the photo just now.');
    await userEvent.click(screen.getByRole('button', { name: 'Use the whole photo' }));
    await screen.findByRole('heading', { level: 1, name: 'Check the recipe' });
    expect(calls.filter((c) => c.key === 'POST /api/imports/photo')).toHaveLength(1);
  });

  it('offers typing when the photo read badly, keeping the photo in view', async () => {
    const calls = fakeApi({
      ...unlocked,
      ...list,
      'GET /api/imports/d1': {
        status: 200,
        body: read({
          readBadly: true,
          ingredients: [
            { text: '2 bl0cks hall0umi', needsCheck: true },
            { text: '3 rcd pcppcrs', needsCheck: true },
          ],
        }),
      },
      'POST /api/imports/d1/save': { status: 201, body: { id: 'r1' } },
      'GET /api/recipes/r1': { status: 404, body: { detail: 'Not found.' } },
    });
    renderApp('/imports/d1');
    expect(await screen.findByText('This photo didn’t read well. Check each line against it, or type the ingredients in.')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Type them in instead' }));
    const box = screen.getByRole('textbox', { name: 'Ingredients, one per line' });
    expect(box).toHaveValue('2 bl0cks hall0umi\n3 rcd pcppcrs');
    await waitFor(() => expect(box).toHaveFocus());
    expect(screen.getByRole('img', { name: 'The photo you took of the recipe' })).toBeInTheDocument();
    await userEvent.clear(box);
    await userEvent.type(box, '2 blocks halloumi{Enter}3 red peppers');
    await userEvent.click(screen.getByRole('button', { name: 'Save recipe' }));
    await waitFor(() =>
      expect(sent(calls, 'POST /api/imports/d1/save').ingredients).toEqual([
        '2 blocks halloumi',
        '3 red peppers',
      ]),
    );
  });

  it('says the photo goes to the AI service before it is read', async () => {
    fakeApi({ ...unlocked, ...list });
    await pickAPhoto();
    expect(screen.getByText('Reading sends the photo, and nothing else, to the AI service.')).toBeInTheDocument();
    drag([20, 100], [200, 300]);
    expect(screen.queryByText(/to the AI service/)).not.toBeInTheDocument();
  });

  it('hides reading from a photo when there is no AI', async () => {
    const calls = fakeApi({ ...unlocked, ...list, ...aiOff });
    renderApp('/recipes/new');
    expect(await screen.findByRole('button', { name: 'Paste the recipe text' })).toBeInTheDocument();
    await waitFor(() => expect(calls.some((c) => c.key === 'GET /api/ai')).toBe(true));
    expect(screen.queryByLabelText('Read from a photo')).not.toBeInTheDocument();
    expect(screen.queryByText(/allowance/)).not.toBeInTheDocument();
  });

  it('pauses reading from a photo once the month’s AI allowance is used', async () => {
    fakeApi({ ...unlocked, ...list, ...aiLimit });
    renderApp('/recipes/new');
    expect(
      await screen.findByText('This month’s AI allowance has been used up. It starts again on 1 January. Until then, reading photos is paused.'),
    ).toBeInTheDocument();
    expect(screen.queryByLabelText('Read from a photo')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Paste the recipe text' })).toBeInTheDocument();
  });

  it('goes back to Add a recipe if the picked photo has gone, as after a reload', async () => {
    fakeApi({ ...unlocked, ...list });
    const { router } = renderApp('/recipes/new/photo');
    await waitFor(() => expect(router.state.location.pathname).toBe('/recipes/new'));
  });

  it('links a saved recipe to its photo', async () => {
    fakeApi({
      ...unlocked,
      ...list,
      'GET /api/recipes/r1': {
        status: 200,
        body: {
          id: 'r1', title: 'Halloumi traybake', version: 1, tags: [], ingredients: [], steps: [], timesMade: 0,
          cooks: [], coverPicked: false, toBuy: 0, onList: false, sourcePhotoId: 'p1',
        },
      },
    });
    renderApp('/recipes/r1');
    expect(await screen.findByRole('link', { name: /^Your photo of the recipe/ })).toHaveAttribute(
      'href',
      '/api/photos/p1',
    );
  });
});
