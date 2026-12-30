import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { fakeApi, signedIn } from '../../test/fakeApi';
import { renderApp } from '../../test/render';
import type { Recipe } from '../recipe/api';
import type { ImportDraft } from './api';

const linkDraft: ImportDraft = {
  id: 'draft-1',
  kind: 'link',
  sourceUrl: 'https://www.example.com/recipes/chilli',
  createdAt: '2026-12-29T10:00:00Z',
  recipe: {
    title: 'Bean chilli',
    servings: 4,
    prepMinutes: 15,
    cookMinutes: 45,
    sourceUrl: 'https://www.example.com/recipes/chilli',
    ingredients: [
      { text: '1 onion', needsCheck: false },
      { text: '200g', needsCheck: true },
      { text: '2 tins beans', needsCheck: false },
    ],
    steps: ['Fry the onion.', 'Add the beans.'],
  },
};

const textDraft: ImportDraft = {
  id: 'draft-2',
  kind: 'text',
  sourceText: 'Toast\n2 slices bread\nToast it.',
  createdAt: '2026-12-29T10:00:00Z',
  recipe: { title: 'Toast', ingredients: [{ text: '2 slices bread', needsCheck: false }], steps: ['Toast it.'] },
};

const saved: Recipe = {
  id: 'bean-chilli',
  title: 'Bean chilli',
  version: 0,
  tags: [],
  ingredients: [],
  steps: [],
  timesMade: 0,
  cooks: [],
  coverPicked: false,
  toBuy: 0,
  onList: false,
};

describe('Importing', () => {
  it('fills in from a link and opens Check the recipe', async () => {
    const calls = fakeApi({ ...signedIn, 'POST /api/imports/link': { status: 201, body: linkDraft } });
    const { router } = renderApp('/recipes/new');
    await userEvent.type(await screen.findByLabelText('Copy from a web page'), 'https://www.example.com/recipes/chilli');
    await userEvent.click(screen.getByRole('button', { name: 'Fill in for me' }));

    expect(await screen.findByRole('heading', { level: 1, name: 'Check the recipe' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/imports/draft-1');
    expect(calls.find((c) => c.key === 'POST /api/imports/link')?.body).toEqual({
      url: 'https://www.example.com/recipes/chilli',
    });
    expect(screen.getByText('Filled in from the web page. Check it over before you save.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /example\.com/ })).toHaveAttribute(
      'href',
      'https://www.example.com/recipes/chilli',
    );
    expect(screen.getByLabelText('Name')).toHaveValue('Bean chilli');
    expect(screen.getByLabelText('Serves')).toHaveValue(4);
    expect(screen.getByLabelText('Ingredient 2')).toHaveValue('200g');
    expect(screen.getByLabelText('Ingredient 2')).toHaveAccessibleDescription('Check this one');
    expect(screen.getByLabelText('Method, one step per line')).toHaveValue('Fry the onion.\nAdd the beans.');
  });

  it('offers pasting when the page has no recipe data', async () => {
    fakeApi({
      ...signedIn,
      'POST /api/imports/link': {
        status: 422,
        body: { detail: 'We couldn’t read a recipe on that page. Copy its text and paste it here.', pasteInstead: true },
      },
    });
    renderApp('/recipes/new');
    const toggle = await screen.findByRole('button', { name: 'Paste the recipe text' });
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    await userEvent.type(screen.getByLabelText('Copy from a web page'), 'https://www.example.com/blog');
    await userEvent.click(screen.getByRole('button', { name: 'Fill in for me' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('We couldn’t read a recipe on that page.');
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    await waitFor(() => expect(screen.getByLabelText('Recipe text')).toHaveFocus());
  });

  it('shows a refused link against the link field', async () => {
    fakeApi({
      ...signedIn,
      'POST /api/imports/link': {
        status: 400,
        body: {
          detail: 'Check the highlighted fields.',
          errors: { url: 'That link goes to a private or local address, so the app won’t open it.' },
        },
      },
    });
    renderApp('/recipes/new');
    const input = await screen.findByLabelText('Copy from a web page');
    await userEvent.type(input, 'http://192.168.1.1/');
    await userEvent.click(screen.getByRole('button', { name: 'Fill in for me' }));
    await waitFor(() => expect(input).toHaveAccessibleDescription(/private or local address/));
    expect(input).toHaveFocus();
    expect(input).toHaveAttribute('aria-invalid', 'true');
  });

  it('sorts pasted text and shows it beside the draft', async () => {
    const calls = fakeApi({ ...signedIn, 'POST /api/imports/text': { status: 201, body: textDraft } });
    renderApp('/recipes/new');
    await userEvent.click(await screen.findByRole('button', { name: 'Paste the recipe text' }));
    await userEvent.click(screen.getByRole('button', { name: 'Sort into a recipe' }));
    expect(screen.getByLabelText('Recipe text')).toHaveAccessibleDescription('Paste the recipe’s text.');

    await userEvent.type(screen.getByLabelText('Recipe text'), 'Toast{enter}2 slices bread{enter}Toast it.');
    await userEvent.click(screen.getByRole('button', { name: 'Sort into a recipe' }));
    expect(
      await screen.findByText('Sorted from the text you pasted. Check that each line landed in the right place.'),
    ).toBeInTheDocument();
    expect(calls.find((c) => c.key === 'POST /api/imports/text')?.body).toEqual({
      text: 'Toast\n2 slices bread\nToast it.',
    });
    expect(screen.getByLabelText('The text you pasted')).toHaveTextContent('2 slices bread');
  });

  it('lets lines be fixed, removed and added, then saves', async () => {
    const calls = fakeApi({
      ...signedIn,
      'GET /api/imports/draft-1': { status: 200, body: linkDraft },
      'POST /api/imports/draft-1/save': { status: 201, body: saved },
      'GET /api/recipes/bean-chilli': { status: 200, body: saved },
    });
    const { router } = renderApp('/imports/draft-1');
    const lines = await screen.findByRole('group', { name: 'Ingredients' });

    await userEvent.click(within(lines).getByRole('button', { name: 'It’s right' }));
    expect(within(lines).queryByText('Check this one')).not.toBeInTheDocument();
    await userEvent.click(within(lines).getByRole('button', { name: 'Remove 1 onion' }));
    expect(within(lines).getAllByRole('textbox').map((i) => (i as HTMLInputElement).value)).toEqual([
      '200g',
      '2 tins beans',
    ]);
    await userEvent.click(within(lines).getByRole('button', { name: 'Add an ingredient' }));
    await waitFor(() => expect(within(lines).getByLabelText('Ingredient 3')).toHaveFocus());
    await userEvent.type(within(lines).getByLabelText('Ingredient 3'), 'salt');
    await userEvent.click(screen.getByRole('button', { name: 'Save recipe' }));

    await waitFor(() => expect(router.state.location.pathname).toBe('/recipes/bean-chilli'));
    expect(calls.find((c) => c.key === 'POST /api/imports/draft-1/save')?.body).toMatchObject({
      title: 'Bean chilli',
      servings: 4,
      sourceUrl: 'https://www.example.com/recipes/chilli',
      ingredients: ['200g', '2 tins beans', 'salt'],
      steps: ['Fry the onion.', 'Add the beans.'],
    });
    expect(await screen.findByText('Recipe saved.')).toBeInTheDocument();
  });

  it('discards a draft', async () => {
    const calls = fakeApi({
      ...signedIn,
      'GET /api/imports/draft-2': { status: 200, body: textDraft },
      'DELETE /api/imports/draft-2': { status: 204 },
    });
    const { router } = renderApp('/imports/draft-2');
    await userEvent.click(await screen.findByRole('button', { name: 'Discard this draft' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/recipes/new'));
    expect(calls.map((c) => c.key)).toContain('DELETE /api/imports/draft-2');
    expect(await screen.findByText('Draft discarded.')).toBeInTheDocument();
  });

  it('says when a draft has gone', async () => {
    fakeApi({ ...signedIn, 'GET /api/imports/old': { status: 404, body: { detail: 'Not found.' } } });
    renderApp('/imports/old');
    expect(await screen.findByRole('heading', { name: 'This draft has gone' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Add a recipe' })).toHaveAttribute('href', '/recipes/new');
  });
});
