import { useRef, useState, type FormEvent, type ReactNode } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import { Icon } from '../../app/icons';
import { ApiError } from '../../api/client';
import { Field, FormError, TextAreaField } from '../../components/forms';
import { useToast } from '../../components/toast';
import { useFormErrors } from '../../components/useFormErrors';
import { discardImport, draftPhotoUrl, saveImport, useImport, type ImportDraft } from '../importing/api';
import { plural } from '../shopping/api';
import { ImportChoices } from '../importing/ImportChoices';
import { deleteRecipe, restoreRecipe, saveRecipe, useRecipe, type Recipe, type RecipeRequest } from './api';
import { ingredientsToText, siteName, toLines, toTags } from './text';
import './RecipeFormPage.css';

export function NewRecipePage() {
  return (
    <RecipeFormLayout title="Add a recipe" back={<BackLink to="/" label="All recipes" />}>
      <ImportChoices />
      <h2 className="type-it-in">Or type it in</h2>
      <RecipeForm mode={{ kind: 'new' }} />
    </RecipeFormLayout>
  );
}

export function EditRecipePage() {
  const { id = '' } = useParams();
  const recipe = useRecipe(id);
  if (recipe.isPending) return <Loading what="recipe" />;
  if (recipe.isError) {
    return <NotThere error={recipe.error} title="Recipe not found" detail="It may have been deleted." />;
  }
  return (
    <RecipeFormLayout
      title="Edit recipe"
      back={<BackLink to={`/recipes/${recipe.data.id}`} label={recipe.data.title} />}
    >
      <RecipeForm
        key={`${recipe.data.id}:${recipe.data.version}`}
        mode={{ kind: 'edit', recipe: recipe.data }}
      />
    </RecipeFormLayout>
  );
}

/** "Check the recipe": an imported draft beside its source. Nothing is saved until Save. */
export function CheckRecipePage() {
  const { id = '' } = useParams();
  const draft = useImport(id);
  if (draft.isPending) return <Loading what="draft" />;
  if (draft.isError) {
    return (
      <NotThere
        error={draft.error}
        title="This draft has gone"
        detail="Drafts are kept for 7 days, and go once they’re saved or discarded."
        action={
          <Link to="/recipes/new" className="button button-secondary">
            Add a recipe
          </Link>
        }
      />
    );
  }
  const d = draft.data;
  if (d.kind === 'photo') {
    return (
      <RecipeFormLayout title="Check the recipe" back={<BackLink to="/" label="All recipes" />}>
        <RecipeForm
          mode={{ kind: 'draft', draft: d }}
          top={(toCheck) => (
            <>
              <p className="review-text">
                {toCheck
                  ? `Text from photos can have mistakes. ${plural(toCheck, 'line')} to check against your photo.`
                  : 'All lines checked.'}
              </p>
              <img src={draftPhotoUrl(d.id)} alt="The photo you took of the recipe" className="review-photo" />
            </>
          )}
        />
      </RecipeFormLayout>
    );
  }
  const summary =
    d.kind === 'text'
      ? 'Sorted from the text you pasted. Check that each line landed in the right place.'
      : 'Filled in from the web page. Check it over before you save.';
  return (
    <RecipeFormLayout title="Check the recipe" back={<BackLink to="/" label="All recipes" />}>
      <p className="review-text">{summary}</p>
      {d.kind === 'link' && d.sourceUrl && (
        <p className="review-source">
          From{' '}
          <a href={d.sourceUrl} target="_blank" rel="noopener noreferrer">
            {siteName(d.sourceUrl)}
            <span className="visually-hidden"> (opens in a new tab)</span>
          </a>
        </p>
      )}
      {d.kind === 'text' && d.sourceText && (
        <details className="review-pasted" open>
          <summary>The text you pasted</summary>
          <div className="review-pasted-text" tabIndex={0} aria-label="The text you pasted">
            {d.sourceText}
          </div>
        </details>
      )}
      <RecipeForm mode={{ kind: 'draft', draft: d }} />
    </RecipeFormLayout>
  );
}

function RecipeFormLayout({ title, back, children }: { title: string; back: ReactNode; children: ReactNode }) {
  return (
    <div className="recipe-form-page">
      <div>
        {back}
        <h1 className="page-title">{title}</h1>
      </div>
      {children}
    </div>
  );
}

function BackLink({ to, label }: { to: string; label: string }) {
  return (
    <Link to={to} className="back-link">
      <Icon name="back" size={22} />
      {label}
    </Link>
  );
}

function Loading({ what }: { what: string }) {
  return (
    <p className="visually-hidden" role="status">
      Loading {what}
    </p>
  );
}

function NotThere({ error, title, detail, action }: { error: Error; title: string; detail: string; action?: ReactNode }) {
  const gone = error instanceof ApiError && error.status === 404;
  return (
    <RecipeFormLayout title={gone ? title : 'Couldn’t load this'} back={<BackLink to="/" label="All recipes" />}>
      <p role="alert">{gone ? detail : error.message}</p>
      {gone && action && <div>{action}</div>}
    </RecipeFormLayout>
  );
}

type Mode = { kind: 'new' } | { kind: 'edit'; recipe: Recipe } | { kind: 'draft'; draft: ImportDraft };

type Line = { key: number; text: string; check: boolean };

const numberText = (n?: number | null) => (n == null ? '' : String(n));
const toNumber = (text: string) => (text.trim() === '' ? null : Number(text));

/** Name, portions and times, ingredients, method, tags and link. Ingredients are one box, or one line each for a draft. */
function RecipeForm({ mode, top }: { mode: Mode; top?: (toCheck: number) => ReactNode }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const toast = useToast();
  const errors = useFormErrors();
  const recipe = mode.kind === 'edit' ? mode.recipe : undefined;
  const draft = mode.kind === 'draft' ? mode.draft.recipe : undefined;
  const start = recipe ?? draft;

  const [busy, setBusy] = useState(false);
  const [title, setTitle] = useState(start?.title ?? '');
  const [servings, setServings] = useState(numberText(start?.servings));
  const [prep, setPrep] = useState(numberText(start?.prepMinutes));
  const [cook, setCook] = useState(numberText(start?.cookMinutes));
  const [ingredients, setIngredients] = useState(recipe ? ingredientsToText(recipe.ingredients) : '');
  const [lines, setLines] = useState<Line[]>(() =>
    (draft?.ingredients ?? []).map((l, i) => ({ key: i, text: l.text, check: l.needsCheck })),
  );
  const nextKey = useRef(draft?.ingredients.length ?? 0);
  const [steps, setSteps] = useState(start ? start.steps.join('\n') : '');
  const [tags, setTags] = useState(recipe ? recipe.tags.join(', ') : '');
  const [sourceUrl, setSourceUrl] = useState(start?.sourceUrl ?? '');
  const linesBox = useRef<HTMLDivElement>(null);
  // A photo that read badly offers typing the ingredients instead, beside the photo.
  const readBadly = mode.kind === 'draft' && mode.draft.kind === 'photo' && (mode.draft.read === false || !!draft?.readBadly);
  const [typing, setTyping] = useState(false);
  const typedBox = useRef<HTMLTextAreaElement>(null);

  const field = (name: string) =>
    errors.fields[name] ?? Object.entries(errors.fields).find(([key]) => key.startsWith(`${name}[`))?.[1];

  function focusLine(index: number) {
    requestAnimationFrame(() => {
      const inputs = linesBox.current?.querySelectorAll<HTMLInputElement>('input');
      const target = inputs?.[Math.min(index, inputs.length - 1)];
      (target ?? linesBox.current?.querySelector<HTMLButtonElement>('.add-line'))?.focus();
    });
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    errors.clear();
    const problems: Record<string, string> = {};
    if (!title.trim()) problems.title = 'Add a name.';
    for (const [name, text] of [
      ['servings', servings],
      ['prepMinutes', prep],
      ['cookMinutes', cook],
    ] as const) {
      const n = toNumber(text);
      if (n != null && (!Number.isInteger(n) || n < 0)) problems[name] = 'Use a whole number.';
    }
    if (Object.keys(problems).length) {
      errors.show(new ApiError(400, 'Check the highlighted fields.', problems));
      errors.focusFirst(form);
      return;
    }
    const body: RecipeRequest = {
      title,
      description: start?.description ?? undefined,
      sourceUrl: sourceUrl.trim() || undefined,
      servings: toNumber(servings) ?? undefined,
      prepMinutes: toNumber(prep) ?? undefined,
      cookMinutes: toNumber(cook) ?? undefined,
      ingredients: draft && !typing ? lines.map((l) => l.text.trim()).filter(Boolean) : toLines(ingredients),
      steps: toLines(steps),
      tags: toTags(tags),
      version: recipe?.version,
    };
    setBusy(true);
    try {
      const saved =
        mode.kind === 'draft'
          ? await saveImport(queryClient, mode.draft.id, body)
          : await saveRecipe(queryClient, recipe?.id, body);
      toast('Recipe saved.', { next: true });
      await navigate(`/recipes/${saved.id}`);
    } catch (e) {
      errors.show(e);
      errors.focusFirst(form);
      setBusy(false);
    }
  }

  async function remove() {
    if (!recipe) return;
    setBusy(true);
    try {
      await deleteRecipe(queryClient, recipe.id);
    } catch (e) {
      errors.show(e);
      setBusy(false);
      return;
    }
    toast(`‘${recipe.title}’ deleted.`, {
      next: true,
      action: {
        label: 'Undo',
        run: async () => {
          try {
            await restoreRecipe(queryClient, recipe.id);
            toast(`‘${recipe.title}’ is back.`);
          } catch (e) {
            toast(e instanceof ApiError ? e.message : 'Couldn’t undo. Try again.');
          }
        },
      },
    });
    await navigate('/');
  }

  async function discard() {
    if (mode.kind !== 'draft') return;
    setBusy(true);
    try {
      await discardImport(queryClient, mode.draft.id);
    } catch (e) {
      errors.show(e);
      setBusy(false);
      return;
    }
    toast('Draft discarded.', { next: true });
    await navigate('/recipes/new');
  }

  const put = (key: number, change: Partial<Line>) =>
    setLines((all) => all.map((l) => (l.key === key ? { ...l, ...change } : l)));

  return (
    <>
      {top?.(typing ? 0 : lines.filter((l) => l.check).length)}
      <form className="recipe-form" onSubmit={submit} noValidate>
        <Field
          label="Name"
          name="title"
          value={title}
          onChange={(e) => setTitle(e.target.value)}
          error={field('title')}
          maxLength={200}
        />

        <div className="number-fields">
          <Field
            label="Serves"
            type="number"
            inputMode="numeric"
            min={1}
            max={100}
            step={1}
            value={servings}
            onChange={(e) => setServings(e.target.value)}
            error={field('servings')}
          />
          <Field
            label="Prep, minutes"
            type="number"
            inputMode="numeric"
            min={0}
            step={1}
            value={prep}
            onChange={(e) => setPrep(e.target.value)}
            error={field('prepMinutes')}
          />
          <Field
            label="Cooking, minutes"
            type="number"
            inputMode="numeric"
            min={0}
            step={1}
            value={cook}
            onChange={(e) => setCook(e.target.value)}
            error={field('cookMinutes')}
          />
        </div>

        {draft && !typing ? (
          <div className="draft-lines" ref={linesBox} role="group" aria-labelledby="draft-lines-title">
            <span id="draft-lines-title" className="field-label">
              Ingredients
            </span>
            {readBadly && (
              <div className="read-badly">
                <p>
                  {lines.length
                    ? 'This photo didn’t read well. Check each line against it, or type the ingredients in.'
                    : 'We couldn’t find any ingredients on this photo. Type them in, looking at the photo.'}
                </p>
                <button
                  type="button"
                  className="button button-secondary"
                  onClick={() => {
                    setIngredients(lines.map((l) => l.text.trim()).filter(Boolean).join('\n'));
                    setTyping(true);
                    requestAnimationFrame(() => typedBox.current?.focus());
                  }}
                >
                  Type them in instead
                </button>
              </div>
            )}
            {field('ingredients') && <p className="field-error">{field('ingredients')}</p>}
            {lines.map((line, i) => (
              <div key={line.key} className={`draft-line${line.check ? ' draft-line-check' : ''}`}>
                <div className="draft-line-row">
                  <input
                    className="input"
                    aria-label={`Ingredient ${i + 1}`}
                    aria-describedby={line.check ? `check-${line.key}` : undefined}
                    value={line.text}
                    onChange={(e) => put(line.key, { text: e.target.value })}
                  />
                  <button
                    type="button"
                    className="icon-button remove-line"
                    aria-label={`Remove ${line.text.trim() || 'line'}`}
                    onClick={() => {
                      setLines((all) => all.filter((l) => l.key !== line.key));
                      focusLine(i);
                    }}
                  >
                    <Icon name="close" size={20} />
                  </button>
                </div>
                {line.check && (
                  <div className="draft-line-note">
                    <span id={`check-${line.key}`}>Check this one</span>
                    <button type="button" className="link-button" onClick={() => put(line.key, { check: false })}>
                      It’s right
                    </button>
                  </div>
                )}
              </div>
            ))}
            <div>
              <button
                type="button"
                className="link-button add-line"
                onClick={() => {
                  setLines((all) => [...all, { key: nextKey.current++, text: '', check: false }]);
                  focusLine(lines.length);
                }}
              >
                Add an ingredient
              </button>
            </div>
          </div>
        ) : (
          <TextAreaField
            ref={typedBox}
            label="Ingredients, one per line"
            hint="A line ending in a colon, like “For the sauce:”, starts a section."
            rows={8}
            value={ingredients}
            onChange={(e) => setIngredients(e.target.value)}
            error={field('ingredients')}
          />
        )}
        <TextAreaField
          label="Method, one step per line"
          rows={6}
          value={steps}
          onChange={(e) => setSteps(e.target.value)}
          error={field('steps')}
        />
        <Field
          label="Tags, with commas between"
          placeholder="Weeknight, freezer"
          value={tags}
          onChange={(e) => setTags(e.target.value)}
          error={field('tags')}
        />
        <Field
          label="Link to the original"
          hint="Optional."
          type="url"
          inputMode="url"
          placeholder="https://"
          value={sourceUrl}
          onChange={(e) => setSourceUrl(e.target.value)}
          error={field('sourceUrl')}
        />

        <FormError message={errors.form} />
        <div className="form-actions">
          <button type="submit" className="button button-primary" disabled={busy}>
            Save recipe
          </button>
          {mode.kind === 'draft' && (
            <button type="button" className="link-button" onClick={() => void discard()} disabled={busy}>
              Discard this draft
            </button>
          )}
        </div>
      </form>

      {recipe && (
        <section className="recipe-delete" aria-label="Delete">
          <button type="button" className="link-button" onClick={() => void remove()} disabled={busy}>
            Delete recipe
          </button>
          <p className="muted">You can undo this straight after.</p>
        </section>
      )}
    </>
  );
}
