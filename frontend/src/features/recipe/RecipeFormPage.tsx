import { useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import { Icon } from '../../app/icons';
import { ApiError } from '../../api/client';
import { Field, FormError, TextAreaField } from '../../components/forms';
import { useToast } from '../../components/toast';
import { useFormErrors } from '../auth/useFormErrors';
import { deleteRecipe, restoreRecipe, saveRecipe, useRecipe, type Recipe, type RecipeRequest } from './api';
import { ingredientsToText, toLines, toTags } from './text';
import './RecipeFormPage.css';

export function NewRecipePage() {
  return <RecipeForm />;
}

export function EditRecipePage() {
  const { id = '' } = useParams();
  const recipe = useRecipe(id);
  if (recipe.isPending) {
    return (
      <p className="visually-hidden" role="status">
        Loading recipe
      </p>
    );
  }
  if (recipe.isError) {
    const gone = recipe.error instanceof ApiError && recipe.error.status === 404;
    return (
      <div className="recipe-form-page">
        <BackLink to="/" label="All recipes" />
        <h1 className="page-title">{gone ? 'Recipe not found' : 'Couldn’t load this recipe'}</h1>
        <p role="alert">{gone ? 'It may have been deleted.' : recipe.error.message}</p>
      </div>
    );
  }
  return <RecipeForm key={`${recipe.data.id}:${recipe.data.version}`} recipe={recipe.data} />;
}

function BackLink({ to, label }: { to: string; label: string }) {
  return (
    <Link to={to} className="back-link">
      <Icon name="back" size={22} />
      {label}
    </Link>
  );
}

const numberText = (n?: number | null) => (n == null ? '' : String(n));
const toNumber = (text: string) => (text.trim() === '' ? null : Number(text));

/** "Add a recipe" and "Edit recipe": one box of ingredient lines and one of steps, as in the design. */
function RecipeForm({ recipe }: { recipe?: Recipe }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const toast = useToast();
  const errors = useFormErrors();
  const [busy, setBusy] = useState(false);
  const [title, setTitle] = useState(recipe?.title ?? '');
  const [servings, setServings] = useState(numberText(recipe?.servings));
  const [prep, setPrep] = useState(numberText(recipe?.prepMinutes));
  const [cook, setCook] = useState(numberText(recipe?.cookMinutes));
  const [ingredients, setIngredients] = useState(recipe ? ingredientsToText(recipe.ingredients) : '');
  const [steps, setSteps] = useState(recipe ? recipe.steps.join('\n') : '');
  const [tags, setTags] = useState(recipe ? recipe.tags.join(', ') : '');
  const [sourceUrl, setSourceUrl] = useState(recipe?.sourceUrl ?? '');

  const field = (name: string) =>
    errors.fields[name] ??
    Object.entries(errors.fields).find(([key]) => key.startsWith(`${name}[`))?.[1];

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    errors.clear();
    const problems: Record<string, string> = {};
    if (!title.trim()) problems.title = 'Add a name.';
    for (const [name, text] of [['servings', servings], ['prepMinutes', prep], ['cookMinutes', cook]] as const) {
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
      description: recipe?.description ?? undefined,
      sourceUrl: sourceUrl.trim() || undefined,
      servings: toNumber(servings) ?? undefined,
      prepMinutes: toNumber(prep) ?? undefined,
      cookMinutes: toNumber(cook) ?? undefined,
      ingredients: toLines(ingredients),
      steps: toLines(steps),
      tags: toTags(tags),
      version: recipe?.version,
    };
    setBusy(true);
    try {
      const saved = await saveRecipe(queryClient, recipe?.id, body);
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

  return (
    <div className="recipe-form-page">
      <div>
        {recipe ? (
          <BackLink to={`/recipes/${recipe.id}`} label={recipe.title} />
        ) : (
          <BackLink to="/" label="All recipes" />
        )}
        <h1 className="page-title">{recipe ? 'Edit recipe' : 'Add a recipe'}</h1>
      </div>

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

        <TextAreaField
          label="Ingredients, one per line"
          hint="A line ending in a colon, like “For the sauce:”, starts a section."
          rows={8}
          value={ingredients}
          onChange={(e) => setIngredients(e.target.value)}
          error={field('ingredients')}
        />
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
        <div>
          <button type="submit" className="button button-primary" disabled={busy}>
            Save recipe
          </button>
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
    </div>
  );
}
