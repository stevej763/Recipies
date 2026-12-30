import { useEffect, useRef, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router';
import { ApiError } from '../../api/client';
import { Icon } from '../../app/icons';
import { Dialog } from '../../components/dialog';
import { useRecipe, type Recipe } from '../recipe/api';
import { bySection, shortDate } from '../recipe/text';
import { logCook } from './api';
import { forgetProgress, readProgress, saveProgress } from './progress';
import { ingredientText, stepIngredients } from './steps';
import { useScreenOn } from './wakeLock';
import { useRecipePaths } from '../session/readOnly';
import './CookModePage.css';

const MAX_SERVES = 99;

/** Cook mode: one step at a time in large text, with the screen kept on. */
export function CookModePage() {
  const { id = '' } = useParams();
  const recipe = useRecipe(id);
  const paths = useRecipePaths();

  if (recipe.isPending) {
    return (
      <div className="cook-mode">
        <p className="visually-hidden" role="status">
          Loading
        </p>
      </div>
    );
  }
  if (recipe.isError || recipe.data.steps.length === 0) {
    const gone = recipe.error instanceof ApiError && recipe.error.status === 404;
    return (
      <div className="cook-mode">
        <Link to={recipe.data ? paths.recipe(id) : paths.all} className="back-link">
          <Icon name="back" size={22} />
          {recipe.data ? 'Back to recipe' : 'All recipes'}
        </Link>
        <h1 className="page-title">
          {recipe.data ? 'No method yet' : gone ? 'Recipe not found' : 'Couldn’t load this recipe'}
        </h1>
        <p role="alert" className="cook-problem">
          {recipe.data
            ? paths.readOnly
              ? 'This recipe has no steps to cook from.'
              : 'Add the steps to the recipe to cook from it here.'
            : gone ? 'It may have been deleted.' : recipe.error.message}
        </p>
      </div>
    );
  }
  return <Cooking key={recipe.data.id} recipe={recipe.data} />;
}

function Cooking({ recipe }: { recipe: Recipe }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const screen = useScreenOn();
  const paths = useRecipePaths();
  const [saved] = useState(() => readProgress(recipe.id));
  const last = recipe.steps.length - 1;
  const [step, setStep] = useState(() => Math.min(Math.max(saved?.step ?? 0, 0), last));
  const own = recipe.servings ?? null;
  const serves = own ? servesFrom(params.get('serves')) ?? saved?.serves ?? own : undefined;
  const factor = own && serves ? serves / own : 1;
  const [showAll, setShowAll] = useState(false);
  const [finishing, setFinishing] = useState(false);
  const [problem, setProblem] = useState('');
  const stepRef = useRef<HTMLDivElement>(null);
  const moved = useRef(false);

  useEffect(() => {
    saveProgress(recipe.id, { step, serves });
  }, [recipe.id, step, serves]);

  // A new step goes to the top of its area, in case the last one was scrolled.
  useEffect(() => {
    if (!moved.current) return;
    stepRef.current?.scrollTo?.({ top: 0 });
  }, [step]);

  function go(to: number) {
    moved.current = true;
    setProblem('');
    setStep(to);
  }

  function leave() {
    forgetProgress(recipe.id);
    void navigate(paths.recipe(recipe.id));
  }

  async function finish() {
    // Without the PIN, finishing just goes back to the recipe: saving that you made it is a change.
    if (paths.readOnly) {
      leave();
      return;
    }
    setFinishing(true);
    setProblem('');
    try {
      const cook = await logCook(queryClient, recipe.id, serves);
      forgetProgress(recipe.id);
      void navigate(`/recipes/${recipe.id}/cooks/${cook.id}`, { replace: true });
    } catch (error) {
      setProblem(error instanceof Error ? `Couldn’t save that you made it. ${error.message}` : 'Couldn’t save. Try again.');
      setFinishing(false);
    }
  }

  const text = recipe.steps[step]!;
  const uses = stepIngredients(text, recipe.ingredients);
  const isLast = step === last;

  return (
    <div className="cook-mode">
      <div className="cook-top">
        <span className="muted cook-recipe">{recipe.title}</span>
        <div className="cook-top-actions">
          {recipe.ingredients.length > 0 && (
            <button type="button" className="cook-ingredients-button" onClick={() => setShowAll(true)}>
              Ingredients
            </button>
          )}
          <button type="button" className="tint-button cook-close" aria-label="Leave cook mode" onClick={leave}>
            <Icon name="close" size={22} />
          </button>
        </div>
      </div>

      {screen === 'asleep' && <p className="muted cook-sleep">Your screen may sleep while you cook.</p>}
      {recipe.nextTime && (
        <section className="cook-next-time" aria-labelledby="cook-next-time-title">
          <h2 id="cook-next-time-title" className="cook-next-time-title">
            Next time
          </h2>
          <p className="cook-next-time-note">
            {recipe.nextTime.note} <span className="muted">From {shortDate(recipe.nextTime.cookedOn)}</span>
          </p>
        </section>
      )}

      <div ref={stepRef} className="cook-step-area">
        <div className="cook-step" aria-live="polite">
          <p className="cook-count">
            Step {step + 1} of {recipe.steps.length}
          </p>
          <h1 className="cook-text">{text}</h1>
          {uses.length > 0 && <p className="cook-uses">{uses.map((line) => ingredientText(line, factor)).join(', ')}</p>}
        </div>
      </div>

      {problem && (
        <p role="alert" className="cook-problem">
          {problem}
        </p>
      )}
      <div className="cook-buttons">
        <button type="button" className="cook-back" onClick={() => (step > 0 ? go(step - 1) : leave())}>
          Back
        </button>
        <button
          type="button"
          className="cook-next"
          disabled={finishing}
          onClick={() => (isLast ? void finish() : go(step + 1))}
        >
          {isLast ? 'Finish' : 'Next step'}
        </button>
      </div>

      {showAll && (
        <Dialog title="Ingredients" intro={serves ? `Serves ${serves}` : undefined} onClose={() => setShowAll(false)}>
          <div className="cook-all">
            {bySection(recipe.ingredients).map((group, i) => (
              <div key={i}>
                {group.section && <h2 className="cook-all-section">{group.section}</h2>}
                <ul className="cook-all-list">
                  {group.lines.map((line) => (
                    <li key={line.id}>
                      {ingredientText(line, factor)}
                      {line.needsCheck && factor !== 1 && <span className="muted"> (not scaled)</span>}
                      {line.optional && <span className="muted"> (optional)</span>}
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
        </Dialog>
      )}
    </div>
  );
}

function servesFrom(value: string | null): number | null {
  const n = Number(value);
  return Number.isInteger(n) && n >= 1 && n <= MAX_SERVES ? n : null;
}
