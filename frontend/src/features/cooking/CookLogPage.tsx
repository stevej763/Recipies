import { useId, useState, type FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate, useParams } from 'react-router';
import { ApiError } from '../../api/client';
import { Icon } from '../../app/icons';
import { Field, FormError, TextAreaField } from '../../components/forms';
import { useToast } from '../../components/toast';
import { setVerdict } from '../ingredient/api';
import { useRecipe, type Recipe } from '../recipe/api';
import { shortDate } from '../recipe/text';
import {
  deleteCook,
  deletePhoto,
  MAKE_AGAIN,
  photoUrl,
  setCover,
  today,
  updateCook,
  uploadPhoto,
  type Cook,
  type MakeAgain,
} from './api';
import { preparePhoto, PhotoProblem } from './resize';
import './CookLogPage.css';

/** “How did it go?”: the photo, “make it again”, the note and the date of one cook. */
export function CookLogPage() {
  const { id = '', cookId = '' } = useParams();
  const recipe = useRecipe(id);

  if (recipe.isPending) {
    return (
      <p className="visually-hidden" role="status">
        Loading
      </p>
    );
  }
  const cook = recipe.data?.cooks.find((c) => c.id === cookId);
  if (recipe.isError || !cook) {
    const gone = !cook || (recipe.error instanceof ApiError && recipe.error.status === 404);
    return (
      <div className="cook-log">
        <BackToRecipe id={id} />
        <h1 className="page-title">{gone ? 'Not in your log' : 'Couldn’t load this'}</h1>
        <p role="alert" className="cook-log-problem">
          {gone ? 'It may have been removed.' : recipe.error?.message}
        </p>
      </div>
    );
  }
  // Keyed so the form starts again from what is saved if another cook opens.
  return <CookForm key={cook.id} recipe={recipe.data} cook={cook} />;
}

function BackToRecipe({ id }: { id: string }) {
  return (
    <Link to={`/recipes/${id}`} className="back-link">
      <Icon name="back" size={22} />
      Back to recipe
    </Link>
  );
}

function CookForm({ recipe, cook }: { recipe: Recipe; cook: Cook }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const toast = useToast();
  const [makeAgain, setMakeAgain] = useState<MakeAgain | null>(cook.makeAgain ?? null);
  const [note, setNote] = useState(cook.nextTimeNote ?? '');
  const [cookedOn, setCookedOn] = useState(cook.cookedOn);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [problem, setProblem] = useState<string>();
  const [saving, setSaving] = useState(false);
  const againId = useId();

  async function save(e: FormEvent) {
    e.preventDefault();
    if (saving) return;
    if (!cookedOn) {
      setErrors({ cookedOn: 'Choose a date.' });
      return;
    }
    setSaving(true);
    setErrors({});
    setProblem(undefined);
    try {
      // Left out means cleared: the server replaces all three.
      await updateCook(queryClient, recipe.id, cook.id, {
        cookedOn,
        makeAgain: makeAgain ?? undefined,
        nextTimeNote: note.trim() || undefined,
      });
      toast('Saved.', { next: true });
      void navigate(`/recipes/${recipe.id}`);
    } catch (error) {
      setSaving(false);
      if (error instanceof ApiError && Object.keys(error.fieldErrors).length) setErrors(error.fieldErrors);
      else setProblem(error instanceof Error ? error.message : 'Couldn’t save. Try again.');
    }
  }

  return (
    <form className="cook-log" onSubmit={save} noValidate>
      <div>
        <BackToRecipe id={recipe.id} />
        <h1 className="page-title">How did it go?</h1>
        <p className="cook-log-intro muted">
          {recipe.title}, {shortDate(cook.cookedOn)}. Already saved. Add anything you want to remember.
        </p>
      </div>

      <Photos recipe={recipe} cook={cook} />

      <div role="group" aria-labelledby={againId} className="make-again">
        <span id={againId} className="field-label">
          Would you make it again?
        </span>
        <div className="make-again-choices">
          {MAKE_AGAIN.map((choice) => (
            <button
              key={choice.value}
              type="button"
              className="make-again-choice"
              aria-pressed={makeAgain === choice.value}
              onClick={() => setMakeAgain((current) => (current === choice.value ? null : choice.value))}
            >
              {choice.label}
            </button>
          ))}
        </div>
      </div>

      {cook.swaps.map((swap) => (
        <SwapVerdict key={swap.substitutionId} swap={swap} />
      ))}

      <TextAreaField
        label="Note for next time"
        rows={3}
        value={note}
        onChange={(e) => setNote(e.target.value)}
        placeholder="Less salt, five more minutes"
        maxLength={2000}
        error={errors.nextTimeNote}
      />

      <Field
        label="When you made it"
        type="date"
        className="input cook-log-date"
        value={cookedOn}
        max={today()}
        onChange={(e) => setCookedOn(e.target.value)}
        error={errors.cookedOn}
      />

      <FormError message={problem} />
      <div>
        <button type="submit" className="button button-primary" disabled={saving}>
          {saving ? 'Saving…' : 'Save'}
        </button>
      </div>

      <RemoveCook recipe={recipe} cook={cook} />
    </form>
  );
}

/** Not drawn in the prototype: after a cook that used a swap, whether it worked. One that didn't is hidden. */
function SwapVerdict({ swap }: { swap: Cook['swaps'][number] }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const labelId = useId();
  const [busy, setBusy] = useState(false);

  async function answer(worked: boolean) {
    setBusy(true);
    try {
      const next = swap.worked === worked ? null : worked;
      await setVerdict(queryClient, swap.substitutionId, next);
      if (next === true) toast('Noted. It’ll be the first swap we suggest.');
      if (next === false) toast('Noted. We won’t suggest it again.');
    } catch (error) {
      toast(error instanceof Error ? error.message : 'Couldn’t save that. Try again.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div role="group" aria-labelledby={labelId} className="make-again">
      <span id={labelId} className="field-label">
        You used {swap.name.charAt(0).toLowerCase() + swap.name.slice(1)} instead of {swap.insteadOf}. Did it work?
      </span>
      <div className="make-again-choices">
        <button type="button" className="make-again-choice" aria-pressed={swap.worked === true} disabled={busy} onClick={() => void answer(true)}>
          It worked
        </button>
        <button type="button" className="make-again-choice" aria-pressed={swap.worked === false} disabled={busy} onClick={() => void answer(false)}>
          It didn’t
        </button>
      </div>
    </div>
  );
}

type Upload = { state: 'idle' } | { state: 'uploading' } | { state: 'failed'; message: string; file?: File };

function Photos({ recipe, cook }: { recipe: Recipe; cook: Cook }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [upload, setUpload] = useState<Upload>({ state: 'idle' });

  async function send(file: File) {
    setUpload({ state: 'uploading' });
    try {
      const photo = await preparePhoto(file);
      await uploadPhoto(queryClient, recipe.id, cook.id, photo);
      setUpload({ state: 'idle' });
      toast('Photo added.');
    } catch (error) {
      // The cook itself is already saved; only the photo needs another go.
      const tooBig = error instanceof PhotoProblem || (error instanceof ApiError && error.fieldErrors.file);
      setUpload({
        state: 'failed',
        message: tooBig ? (error as Error).message : 'Photo didn’t upload. Try again.',
        file: tooBig ? undefined : file,
      });
    }
  }

  async function remove(photoId: string) {
    try {
      await deletePhoto(queryClient, recipe.id, photoId);
      toast('Photo removed.');
    } catch (error) {
      toast(error instanceof Error ? error.message : 'Couldn’t remove it. Try again.');
    }
  }

  async function makeCover(photoId: string) {
    try {
      await setCover(queryClient, recipe.id, photoId);
      toast('Cover photo changed.');
    } catch (error) {
      toast(error instanceof Error ? error.message : 'Couldn’t change the cover. Try again.');
    }
  }

  const busy = upload.state === 'uploading';
  return (
    <div className="cook-photos">
      {cook.photos.length > 0 && (
        <ul className="cook-photo-list" aria-label="Your photos">
          {cook.photos.map((photo, i) => (
            <li key={photo.id} className="cook-photo">
              <img
                src={photoUrl(photo.id)}
                alt={`Your photo of the dish${cook.photos.length > 1 ? `, ${i + 1} of ${cook.photos.length}` : ''}`}
                width={photo.width}
                height={photo.height}
              />
              <div className="cook-photo-actions">
                {recipe.coverPhotoId === photo.id ? (
                  <span className="muted">Cover photo</span>
                ) : (
                  <button type="button" className="link-button" onClick={() => void makeCover(photo.id)}>
                    Use as cover
                  </button>
                )}
                <button
                  type="button"
                  className="link-button"
                  aria-label="Remove this photo"
                  onClick={() => void remove(photo.id)}
                >
                  Remove
                </button>
              </div>
            </li>
          ))}
        </ul>
      )}

      <label className={`photo-drop${busy ? ' is-busy' : ''}`}>
        <Icon name="camera" size={32} />
        <span>
          {busy ? 'Uploading your photo…' : cook.photos.length ? 'Add another photo' : 'Add a photo'}
        </span>
        <input
          type="file"
          accept="image/jpeg,image/png,image/webp"
          className="visually-hidden"
          disabled={busy}
          onChange={(e) => {
            const file = e.target.files?.[0];
            e.target.value = ''; // so the same photo can be picked again
            if (file) void send(file);
          }}
        />
      </label>
      {busy && (
        <p className="visually-hidden" role="status">
          Uploading your photo
        </p>
      )}
      {upload.state === 'failed' && (
        <div role="alert" className="photo-failed">
          <span>{upload.message}</span>
          {upload.file && (
            <button type="button" className="link-button" onClick={() => void send(upload.file!)}>
              Try again
            </button>
          )}
        </div>
      )}
    </div>
  );
}

function RemoveCook({ recipe, cook }: { recipe: Recipe; cook: Cook }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const toast = useToast();
  const [asking, setAsking] = useState(false);
  const [removing, setRemoving] = useState(false);

  async function remove() {
    setRemoving(true);
    try {
      await deleteCook(queryClient, recipe.id, cook.id);
      toast('Removed from your log.', { next: true });
      void navigate(`/recipes/${recipe.id}`, { replace: true });
    } catch (error) {
      setRemoving(false);
      toast(error instanceof Error ? error.message : 'Couldn’t remove it. Try again.');
    }
  }

  if (!asking) {
    return (
      <div className="cook-log-remove">
        <button type="button" className="link-button" onClick={() => setAsking(true)}>
          Remove from your log
        </button>
      </div>
    );
  }
  return (
    <div className="cook-log-remove" role="group" aria-label="Remove from your log">
      <p>
        {cook.photos.length
          ? 'Remove this time and its photos? This can’t be undone.'
          : 'Remove this time from your log?'}
      </p>
      <div className="cook-log-remove-buttons">
        <button type="button" className="button button-primary" disabled={removing} onClick={() => void remove()}>
          Remove
        </button>
        <button type="button" className="button button-secondary" autoFocus onClick={() => setAsking(false)}>
          Keep it
        </button>
      </div>
    </div>
  );
}
