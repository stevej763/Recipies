import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { Icon } from '../../app/icons';
import { ApiError } from '../../api/client';
import plate from '../../assets/plain-plate.svg';
import { formatAmount } from './amounts';
import { useRecipe, type IngredientLine, type Recipe } from './api';
import { bySection, madeText, siteName, timeText } from './text';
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
  return (
    <Link to="/" className="back-link">
      <Icon name="back" size={22} />
      All recipes
    </Link>
  );
}

const MAX_PORTIONS = 24;

function RecipeView({ recipe }: { recipe: Recipe }) {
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
        <Link to={`/recipes/${recipe.id}/edit`} className="link-button">
          Edit
        </Link>
      </div>

      <div className="recipe-hero">
        <img src={plate} alt="" className="recipe-picture" />
        <div className="recipe-head">
          <h1 className="recipe-title">{recipe.title}</h1>
          <p className="muted">{meta}</p>
          {recipe.description && <p className="recipe-description">{recipe.description}</p>}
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
                    <Ingredient key={line.id} line={line} factor={factor} />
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
        </div>
      </div>
    </div>
  );
}

function Ingredient({ line, factor }: { line: IngredientLine; factor: number }) {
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
