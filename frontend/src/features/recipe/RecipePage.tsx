import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate, useParams } from 'react-router';
import { Icon } from '../../app/icons';
import { ApiError } from '../../api/client';
import plate from '../../assets/plain-plate.svg';
import { useToast } from '../../components/toast';
import { logCook, makeAgainLabel, photoUrl, type Cook } from '../cooking/api';
import { HelpPanel } from '../ingredient/HelpPanel';
import { useAddToList } from '../shopping/AddToList';
import { plural } from '../shopping/api';
import { formatAmount } from './amounts';
import { useRecipe, type IngredientLine, type Recipe } from './api';
import { bySection, madeText, shortDate, siteName, timeText } from './text';
import { useReadOnly, useRecipePaths } from '../session/readOnly';
import './RecipePage.css';

export function RecipePage() {
  const { id = '' } = useParams();
  const recipe = useRecipe(id);

  if (recipe.isPending) return <LoadingRecipe />;
  if (recipe.isError) {
    const gone = recipe.error instanceof ApiError && recipe.error.status === 404;
    return (
      <div className="recipe">
        <BackLink />
        <h1 className="page-title">{gone ? 'Recipe not found' : 'Couldn’t load this recipe'}</h1>
        <p role="alert" className="recipe-problem">
          {gone ? 'It may have been deleted.' : recipe.error.message}
        </p>
      </div>
    );
  }
  // Keyed so the portions start again from the recipe's own when another recipe opens.
  return <RecipeView key={recipe.data.id} recipe={recipe.data} />;
}

function BackLink() {
  const paths = useRecipePaths();
  return (
    <Link to={paths.all} className="back-link">
      <Icon name="back" size={22} />
      All recipes
    </Link>
  );
}

const MAX_PORTIONS = 24;

function RecipeView({ recipe }: { recipe: Recipe }) {
  const paths = useRecipePaths();
  const readOnly = paths.readOnly;
  const own = recipe.servings ?? null;
  const [portions, setPortions] = useState(own ?? 0);
  const factor = own ? portions / own : 1;
  const meta = [
    timeText(recipe.prepMinutes, recipe.cookMinutes),
    madeText(recipe.timesMade, recipe.lastMadeOn),
    recipe.tags.join(', '),
  ]
    .filter(Boolean)
    .join('. ');

  return (
    <div className="recipe">
      <div className="recipe-top">
        <BackLink />
        {!readOnly && (
          <Link to={`/recipes/${recipe.id}/edit`} className="link-button">
            Edit
          </Link>
        )}
      </div>

      <div className="recipe-hero">
        <img
          src={recipe.coverPhotoId ? photoUrl(recipe.coverPhotoId) : plate}
          alt=""
          className="recipe-picture"
        />
        <div className="recipe-head">
          <h1 className="recipe-title">{recipe.title}</h1>
          <p className="muted">{meta}</p>
          <div className="recipe-actions">
            {!readOnly && (
              <>
                <AddToListButton recipe={recipe} portions={own ? portions : undefined} />
                <MadeThis recipe={recipe} portions={own ? portions : undefined} />
              </>
            )}
            {recipe.steps.length > 0 && (
              <Link
                to={paths.cook(recipe.id, own ? `?serves=${portions}` : '')}
                className={readOnly ? 'button button-primary' : 'button button-secondary'}
              >
                Start cooking
              </Link>
            )}
          </div>
          {recipe.nextTime && (
            <section className="next-time" aria-labelledby="next-time-title">
              <h2 id="next-time-title" className="next-time-title">
                Next time
              </h2>
              <p className="next-time-note">{recipe.nextTime.note}</p>
              <p className="muted next-time-from">From {shortDate(recipe.nextTime.cookedOn)}</p>
            </section>
          )}
          {recipe.description && <p className="recipe-description">{recipe.description}</p>}
          {recipe.sourcePhotoId && (
            <p className="recipe-source">
              <a href={photoUrl(recipe.sourcePhotoId)} target="_blank" rel="noopener noreferrer">
                Your photo of the recipe
                <span className="visually-hidden"> (opens in a new tab)</span>
              </a>
            </p>
          )}
          {recipe.sourceUrl && (
            <p className="recipe-source">
              From{' '}
              <a href={recipe.sourceUrl} target="_blank" rel="noopener noreferrer">
                {siteName(recipe.sourceUrl)}
                <span className="visually-hidden"> (opens in a new tab)</span>
              </a>
            </p>
          )}
        </div>
      </div>

      <div className="recipe-body">
        <section className="recipe-ingredients" aria-labelledby="ingredients-title">
          <div className="recipe-section-head">
            <h2 id="ingredients-title" className="section-title">
              Ingredients
            </h2>
            {own && (
              <div role="group" aria-label="Portions" className="portions">
                <button
                  type="button"
                  className="tint-button"
                  aria-label="Fewer portions"
                  disabled={portions <= 1}
                  onClick={() => setPortions((p) => Math.max(1, p - 1))}
                >
                  <Icon name="minus" size={20} />
                </button>
                <span className="portions-count" aria-live="polite">
                  Serves {portions}
                </span>
                <button
                  type="button"
                  className="tint-button"
                  aria-label="More portions"
                  disabled={portions >= Math.max(MAX_PORTIONS, own)}
                  onClick={() => setPortions((p) => p + 1)}
                >
                  <Icon name="plus" size={20} />
                </button>
              </div>
            )}
          </div>
          {recipe.ingredients.length === 0 ? (
            <p className="muted recipe-empty">No ingredients yet.</p>
          ) : (
            bySection(recipe.ingredients).map((group, i) => (
              <div key={i}>
                {group.section && <h3 className="ingredient-section">{group.section}</h3>}
                <ul className="ingredient-list">
                  {group.lines.map((line) => (
                    <Ingredient key={line.id} line={line} factor={factor} recipe={recipe} />
                  ))}
                </ul>
              </div>
            ))
          )}
        </section>

        <div className="recipe-side">
          <section aria-labelledby="method-title">
            <h2 id="method-title" className="section-title recipe-method-title">
              Method
            </h2>
            {recipe.steps.length === 0 ? (
              <p className="muted recipe-empty">No method yet.</p>
            ) : (
              <ol className="method">
                {recipe.steps.map((step, i) => (
                  <li key={i}>{step}</li>
                ))}
              </ol>
            )}
          </section>
          <CookingLog recipe={recipe} />
        </div>
      </div>
    </div>
  );
}

/** Adds everything not in the cupboard in one tap. Once it's on the list, it links there instead. */
function AddToListButton({ recipe, portions }: { recipe: Recipe; portions?: number }) {
  const { add, dialogs } = useAddToList();
  return (
    <>
      {recipe.onList ? (
        <Link to="/list" className="button button-primary">
          <Icon name="tick" size={22} />
          On your list. View it
        </Link>
      ) : (
        <button
          type="button"
          className="button button-primary"
          onClick={() => add({ id: recipe.id, title: recipe.title, servings: portions }, false, recipe.toBuy)}
        >
          <Icon name="plus" size={22} />
          {recipe.toBuy ? `Add ${plural(recipe.toBuy, 'thing')} to list` : 'You have everything'}
        </button>
      )}
      {dialogs}
    </>
  );
}

/** One tap saves today, then offers a photo. */
function MadeThis({ recipe, portions }: { recipe: Recipe; portions?: number }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const toast = useToast();
  const [saving, setSaving] = useState(false);

  async function made() {
    setSaving(true);
    try {
      const cook = await logCook(queryClient, recipe.id, portions);
      toast('Saved for today.', {
        action: { label: 'Add a photo', run: () => void navigate(`/recipes/${recipe.id}/cooks/${cook.id}`) },
      });
    } catch (error) {
      toast(error instanceof Error ? error.message : 'Couldn’t save. Try again.');
    } finally {
      setSaving(false);
    }
  }

  return (
    <button type="button" className="button button-secondary" disabled={saving} onClick={() => void made()}>
      I made this
    </button>
  );
}

function CookingLog({ recipe }: { recipe: Recipe }) {
  const readOnly = useReadOnly();
  return (
    <section aria-labelledby="cooks-title">
      <h2 id="cooks-title" className="section-title cooks-title">
        Times you’ve made it
      </h2>
      {recipe.cooks.length === 0 ? (
        <p className="muted recipe-empty">
          {readOnly ? 'Not made yet.' : 'Not yet. Press “I made this” after you cook it, then add a photo if you like.'}
        </p>
      ) : (
        <ul className="cooks">
          {recipe.cooks.map((cook) => (
            <CookEntry key={cook.id} recipeId={recipe.id} cook={cook} readOnly={readOnly} />
          ))}
        </ul>
      )}
    </section>
  );
}

function CookEntry({ recipeId, cook, readOnly }: { recipeId: string; cook: Cook; readOnly: boolean }) {
  const date = shortDate(cook.cookedOn);
  const to = `/recipes/${recipeId}/cooks/${cook.id}`;
  const photo = cook.photos[0];
  if (readOnly) {
    // The cook's own page is for changing it, so here the entry is only to read.
    return (
      <li className="cook">
        {photo && <img src={photoUrl(photo.id, 'small')} alt="" className="cook-picture cook-picture-link" />}
        <span className="cook-line">
          <span className="cook-date">{date}</span> {cook.makeAgain && <span className="muted">{makeAgainLabel(cook.makeAgain)}</span>}
        </span>
        {cook.nextTimeNote && <span className="cook-note">{cook.nextTimeNote}</span>}
      </li>
    );
  }
  return (
    <li className="cook">
      {photo ? (
        // The date below is the link for keyboards and screen readers; the photo is a bigger target for touch.
        <Link to={to} tabIndex={-1} aria-hidden="true" className="cook-picture-link">
          <img src={photoUrl(photo.id, 'small')} alt="" className="cook-picture" />
        </Link>
      ) : (
        <Link to={to} className="cook-add-photo" aria-label={`Add photo for ${date}`}>
          <Icon name="camera" size={20} />
          Add photo
        </Link>
      )}
      <span className="cook-line">
        <Link to={to} className="cook-date">
          {date}
        </Link>{' '}
        {cook.makeAgain && <span className="muted">{makeAgainLabel(cook.makeAgain)}</span>}
      </span>
      {cook.nextTimeNote && <span className="cook-note">{cook.nextTimeNote}</span>}
    </li>
  );
}

/**
 * After the name: “In cupboard”; “Find or swap” in label-pink when the guide covers it; otherwise the usual
 * shop, or “Find it”, as a link to the same help panel. A swap for this cook shows in place of the ingredient.
 */
function Ingredient({ line, factor, recipe }: { line: IngredientLine; factor: number; recipe: Recipe }) {
  const [helping, setHelping] = useState(false);
  const readOnly = useReadOnly();
  if (line.needsCheck || !line.name) {
    // Couldn't be read, so it shows as typed and can't be scaled.
    return (
      <li className="ingredient">
        <span className="ingredient-text">
          {line.text}
          {factor !== 1 && <span className="ingredient-sub">Not scaled</span>}
          {line.optional && <span className="ingredient-sub">Optional</span>}
        </span>
      </li>
    );
  }
  const amount = formatAmount(line, factor);
  const panel = helping && line.ingredientId && (
    <HelpPanel
      ingredientId={line.ingredientId}
      name={line.name}
      recipe={{ id: recipe.id, title: recipe.title }}
      onClose={() => setHelping(false)}
    />
  );
  const open = () => setHelping(true);

  if (readOnly) {
    // Just the line: where to buy it, swaps and the cupboard are for changing things.
    return (
      <li className="ingredient">
        <span className="ingredient-text">
          {amount && (
            <>
              <b>{amount}</b>{' '}
            </>
          )}
          {line.name}
          {line.preparation && `, ${line.preparation}`}
          {line.optional && <span className="ingredient-sub">Optional</span>}
        </span>
      </li>
    );
  }

  if (line.swap) {
    return (
      <li className="ingredient">
        <span className="ingredient-text">
          {line.swap.name}
          <span className="ingredient-sub">Instead of {line.name}, this time</span>
        </span>
        <button type="button" className="find-button" onClick={open} aria-label={`Change the swap for ${line.name}`}>
          Change
        </button>
        {panel}
      </li>
    );
  }
  const hard = line.inGuide && !line.inCupboard;
  return (
    <li className="ingredient">
      <span className="ingredient-text">
        {amount && (
          <>
            <b>{amount}</b>{' '}
          </>
        )}
        {line.name}
        {line.preparation && `, ${line.preparation}`}
        {line.optional && <span className="ingredient-sub">Optional</span>}
        {hard && line.shopName && <span className="ingredient-sub">You bought it at {line.shopName}</span>}
      </span>
      {line.inCupboard ? (
        <span className="ingredient-status">In cupboard</span>
      ) : hard ? (
        <button type="button" className="find-button" onClick={open}>
          Find or swap
        </button>
      ) : (
        line.ingredientId && (
          // The name starts with the words on the button, so speech control can find it by what it shows.
          <button
            type="button"
            className="link-button ingredient-shop"
            onClick={open}
            aria-label={`${line.shopName ?? 'Find it'}: help me find ${line.name}`}
          >
            {line.shopName ?? 'Find it'}
          </button>
        )
      )}
      {panel}
    </li>
  );
}

function LoadingRecipe() {
  return (
    <div className="recipe">
      <p className="visually-hidden" role="status">
        Loading recipe
      </p>
      <div className="recipe-hero" aria-hidden="true">
        <span className="recipe-picture skeleton" />
        <div className="recipe-head">
          <span className="skeleton skeleton-line skeleton-title" />
          <span className="skeleton skeleton-line" style={{ width: '40%' }} />
        </div>
      </div>
    </div>
  );
}
