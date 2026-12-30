import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { Icon } from '../../app/icons';
import plate from '../../assets/plain-plate.svg';
import { photoUrl } from '../cooking/api';
import { SHOWS, useRecipes, type RecipeSummary, type Show } from './api';
import { madeText, timeText } from './text';
import { useAddToList } from '../shopping/AddToList';
import { plural } from '../shopping/api';
import { useRecipePaths } from '../session/readOnly';
import './RecipesPage.css';

const SEARCH_DELAY_MS = 250;

export function RecipesPage() {
  const [params, setParams] = useSearchParams();
  const q = params.get('q') ?? '';
  const showParam = params.get('show');
  const show: Show = SHOWS.some((s) => s.value === showParam) ? (showParam as Show) : 'all';
  const [typed, setTyped] = useState(q);
  const recipes = useRecipes(q.trim(), show);
  const { add, dialogs } = useAddToList();
  const { readOnly } = useRecipePaths();

  // Search as the user types, a moment after they stop. The words live in the address, so Back keeps them.
  useEffect(() => {
    if (typed === q) return;
    const timer = setTimeout(() => {
      setParams(
        (p) => {
          if (typed.trim()) p.set('q', typed);
          else p.delete('q');
          return p;
        },
        { replace: true },
      );
    }, SEARCH_DELAY_MS);
    return () => clearTimeout(timer);
  }, [typed, q, setParams]);

  function pick(value: Show) {
    setParams(
      (p) => {
        if (value === 'all') p.delete('show');
        else p.set('show', value);
        return p;
      },
      { replace: true },
    );
  }

  const searching = q.trim() !== '' || show !== 'all';

  return (
    <div className="page">
      <div className="page-head">
        <h1 className="page-title">
          <span className="phone-only">Recipes</span>
          <span className="wide-only">What are you cooking?</span>
        </h1>
        {!readOnly && (
          <div className="page-actions">
            <Link to="/settings" className="icon-button phone-only" aria-label="Settings">
              <Icon name="settings" size={22} />
            </Link>
            <Link to="/recipes/new" className="button button-primary add-recipe" aria-label="Add a recipe">
              <Icon name="plus" size={22} />
              <span className="wide-only">Add a recipe</span>
            </Link>
          </div>
        )}
      </div>

      <div className="recipe-filters">
        <input
          type="search"
          className="input recipe-search"
          aria-label="Search recipes or ingredients"
          placeholder="Search recipes or ingredients"
          value={typed}
          onChange={(e) => setTyped(e.target.value)}
        />
        <div role="group" aria-label="Show" className="chips">
          {SHOWS.map((s) => (
            <button
              key={s.value}
              type="button"
              className="chip"
              aria-pressed={show === s.value}
              onClick={() => pick(s.value)}
            >
              {s.label}
            </button>
          ))}
        </div>
      </div>

      {recipes.isPending ? (
        <LoadingCards />
      ) : recipes.isError ? (
        <div className="page-problem">
          <p role="alert">{recipes.error.message}</p>
          <button type="button" className="button button-secondary" onClick={() => void recipes.refetch()}>
            Try again
          </button>
        </div>
      ) : recipes.data.length === 0 ? (
        searching ? (
          <p className="muted no-match">
            {readOnly ? 'Nothing matches. Try another word.' : 'Nothing matches. Try another word, or add it as a new recipe.'}
          </p>
        ) : readOnly ? (
          <p className="muted no-match">There are no recipes yet.</p>
        ) : (
          <FirstRecipe />
        )
      ) : (
        <ul className="recipe-grid" aria-label="Recipes">
          {recipes.data.map((r) => (
            <RecipeCard key={r.id} recipe={r} onAdd={() => add({ id: r.id, title: r.title }, false, r.toBuy)} />
          ))}
        </ul>
      )}
      {dialogs}
    </div>
  );
}

function RecipeCard({ recipe, onAdd }: { recipe: RecipeSummary; onAdd: () => void }) {
  const paths = useRecipePaths();
  const need = recipe.onList ? 'On your list' : recipe.toBuy ? `Buy ${plural(recipe.toBuy, 'thing')}` : 'You have it all';
  const meta = [timeText(recipe.prepMinutes, recipe.cookMinutes), madeText(recipe.timesMade, recipe.lastMadeOn)]
    .filter(Boolean)
    .join('. ');
  return (
    <li className="recipe-card">
      <Link to={paths.recipe(recipe.id)} className="recipe-card-link">
        <img
          src={recipe.coverPhotoId ? photoUrl(recipe.coverPhotoId, 'small') : plate}
          alt=""
          className="recipe-card-picture"
          loading="lazy"
        />
        <span className="recipe-card-text">
          <span className="recipe-card-title">{recipe.title}</span>
          <span className="recipe-card-meta">{meta}</span>
          {!paths.readOnly && <span className="recipe-card-need">{need}</span>}
        </span>
      </Link>
      {paths.readOnly ? null : recipe.onList ? (
        <Link to="/list" className="recipe-card-add recipe-card-add-on" aria-label="View shopping list">
          <Icon name="tick" size={22} />
        </Link>
      ) : (
        <button
          type="button"
          className="recipe-card-add"
          aria-label={`Add ingredients for ${recipe.title} to shopping list`}
          onClick={onAdd}
        >
          <Icon name="plus" size={22} />
        </button>
      )}
    </li>
  );
}

function FirstRecipe() {
  return (
    <section className="first-recipe" aria-labelledby="first-recipe-title">
      <h2 id="first-recipe-title" className="section-title">
        Add your first recipe
      </h2>
      <p className="muted">Type in one you cook often. Paste the ingredients in one go, one per line.</p>
      <div>
        <Link to="/recipes/new" className="button button-primary">
          Type it in
        </Link>
      </div>
    </section>
  );
}

/** Grey shapes where the cards will be. No spinner. */
function LoadingCards() {
  return (
    <>
      <p className="visually-hidden" role="status">
        Loading recipes
      </p>
      <ul className="recipe-grid" aria-hidden="true">
        {Array.from({ length: 6 }, (_, i) => (
          <li key={i} className="recipe-card">
            <span className="recipe-card-link">
              <span className="recipe-card-picture skeleton" />
              <span className="recipe-card-text">
                <span className="skeleton skeleton-line" style={{ width: '70%' }} />
                <span className="skeleton skeleton-line" style={{ width: '45%' }} />
              </span>
            </span>
          </li>
        ))}
      </ul>
    </>
  );
}
