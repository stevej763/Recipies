import { useRef, useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import { ApiError } from '../../api/client';
import { Icon } from '../../app/icons';
import { Field, FormError, TextAreaField } from '../../components/forms';
import { limitMessage, useAi } from '../ai/api';
import { importLink, importText, shouldPasteInstead, type ImportDraft } from './api';
import { pickPhoto } from './pickedPhoto';
import './ImportChoices.css';

/**
 * "Copy from a web page", "Read from a photo" and "Paste the recipe text", above "Or type it in". A link
 * and pasted text open Check the recipe; a photo is marked first. AI reads photos, so with no AI key, or
 * once this month's allowance is used, the photo choice is hidden.
 */
export function ImportChoices() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [link, setLink] = useState('');
  const [linkError, setLinkError] = useState<string>();
  const [reading, setReading] = useState(false);
  const [paste, setPaste] = useState(false);
  const [pasteText, setPasteText] = useState('');
  const [pasteError, setPasteError] = useState<string>();
  const [sorting, setSorting] = useState(false);
  const [notice, setNotice] = useState<string>();
  const [problem, setProblem] = useState<string>();
  const linkInput = useRef<HTMLInputElement>(null);
  const pasteBox = useRef<HTMLTextAreaElement>(null);
  const ai = useAi();
  const photos = !!ai.data?.on && !ai.data.limitReached;

  async function open(draft: ImportDraft) {
    queryClient.setQueryData(['import', draft.id], draft);
    await navigate(`/imports/${draft.id}`);
  }

  async function fillIn(event: FormEvent) {
    event.preventDefault();
    setLinkError(undefined);
    setNotice(undefined);
    setProblem(undefined);
    if (!link.trim()) {
      setLinkError('Paste a link to the recipe.');
      linkInput.current?.focus();
      return;
    }
    setReading(true);
    try {
      await open(await importLink(link.trim()));
    } catch (e) {
      setReading(false);
      if (shouldPasteInstead(e)) {
        setNotice(e.message);
        setPaste(true);
        requestAnimationFrame(() => pasteBox.current?.focus());
      } else if (e instanceof ApiError && e.fieldErrors.url) {
        setLinkError(e.fieldErrors.url);
        linkInput.current?.focus();
      } else {
        setProblem(e instanceof ApiError ? e.message : 'Something went wrong. Try again.');
      }
    }
  }

  async function sort(event: FormEvent) {
    event.preventDefault();
    setPasteError(undefined);
    setProblem(undefined);
    if (!pasteText.trim()) {
      setPasteError('Paste the recipe’s text.');
      pasteBox.current?.focus();
      return;
    }
    setSorting(true);
    try {
      await open(await importText(pasteText));
    } catch (e) {
      setSorting(false);
      if (e instanceof ApiError && e.fieldErrors.text) {
        setPasteError(e.fieldErrors.text);
        pasteBox.current?.focus();
      } else {
        setProblem(e instanceof ApiError ? e.message : 'Something went wrong. Try again.');
      }
    }
  }

  return (
    <section className="import-choices" aria-label="Copy a recipe">
      <form className="link-form" onSubmit={fillIn} noValidate>
        <div className="link-field">
          <Field
            ref={linkInput}
            label="Copy from a web page"
            type="url"
            inputMode="url"
            placeholder="Paste a link"
            value={link}
            onChange={(e) => setLink(e.target.value)}
            error={linkError}
            autoComplete="off"
          />
        </div>
        <button type="submit" className="button button-secondary" disabled={reading}>
          {reading ? 'Reading the page…' : 'Fill in for me'}
        </button>
      </form>
      {reading && (
        <p className="visually-hidden" role="status">
          Reading the page
        </p>
      )}

      {/* Photos are read by AI, so the choice is there only when AI can be used. */}
      {photos && (
        <label className="button button-secondary photo-pick">
          <Icon name="camera" size={22} />
          Read from a photo
          <input
            type="file"
            accept="image/jpeg,image/png,image/webp"
            className="photo-pick-input"
            onChange={(e) => {
              const file = e.target.files?.[0];
              if (!file) return;
              pickPhoto(file);
              void navigate('/recipes/new/photo');
            }}
          />
        </label>
      )}
      {ai.data?.on && ai.data.limitReached && (
        <p className="muted">{limitMessage(ai.data)} Until then, reading photos is paused.</p>
      )}

      <button
        type="button"
        className="button button-secondary"
        aria-expanded={paste}
        onClick={() => {
          setPaste(!paste);
          setNotice(undefined);
        }}
      >
        Paste the recipe text
      </button>
      {notice && (
        <p role="alert" className="import-notice">
          {notice}
        </p>
      )}
      {paste && (
        <form className="paste-form" onSubmit={sort} noValidate>
          <TextAreaField
            ref={pasteBox}
            label="Recipe text"
            rows={8}
            value={pasteText}
            onChange={(e) => setPasteText(e.target.value)}
            error={pasteError}
          />
          <div>
            <button type="submit" className="button button-primary" disabled={sorting}>
              Sort into a recipe
            </button>
          </div>
        </form>
      )}
      <FormError message={problem} />
    </section>
  );
}
