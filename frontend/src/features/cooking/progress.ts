import { onForget } from '../../offline/phone';

/**
 * Where cook mode is up to, kept on the phone so it comes back after switching apps, even if the phone
 * closed the page meanwhile. Leaving cook mode or finishing forgets it; so does a long break.
 */
export type CookProgress = { step: number; serves?: number };

const PREFIX = 'recipes.cooking.';
const KEEP_FOR_MS = 12 * 60 * 60 * 1000;

type Saved = CookProgress & { at: number };

export function readProgress(recipeId: string, now = Date.now()): CookProgress | null {
  try {
    const saved = JSON.parse(localStorage.getItem(PREFIX + recipeId) ?? 'null') as Saved | null;
    if (!saved || typeof saved.step !== 'number' || now - saved.at > KEEP_FOR_MS) return null;
    return { step: saved.step, serves: saved.serves };
  } catch {
    return null;
  }
}

export function saveProgress(recipeId: string, progress: CookProgress, now = Date.now()) {
  try {
    localStorage.setItem(PREFIX + recipeId, JSON.stringify({ ...progress, at: now } satisfies Saved));
  } catch {
    // Storage full or switched off: cook mode still works, it just starts again after a reload.
  }
}

export function forgetProgress(recipeId: string) {
  try {
    localStorage.removeItem(PREFIX + recipeId);
  } catch {
    // Nothing kept.
  }
}

// Signing out clears the phone's copy, and this is part of it.
onForget(() => {
  try {
    Object.keys(localStorage)
      .filter((key) => key.startsWith(PREFIX))
      .forEach((key) => localStorage.removeItem(key));
  } catch {
    // Nothing kept.
  }
});
