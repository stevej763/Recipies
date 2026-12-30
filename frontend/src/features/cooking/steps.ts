import { formatAmount } from '../recipe/amounts';
import type { IngredientLine } from '../recipe/api';

/**
 * Words in an ingredient's name that don't say which ingredient it is: describing words, and general
 * ones such as sauce, which would match every sauce. A name made only of these matches as a whole.
 */
const NOT_ENOUGH = new Set([
  'fresh', 'dried', 'frozen', 'tinned', 'canned', 'large', 'small', 'medium', 'big', 'baby', 'red', 'green',
  'yellow', 'white', 'black', 'brown', 'sweet', 'hot', 'mild', 'cold', 'warm', 'plain', 'light', 'dark',
  'ground', 'whole', 'fine', 'extra', 'virgin', 'free', 'range', 'smoked', 'unsalted', 'salted', 'soft', 'hard',
  'ripe', 'of', 'and', 'or', 'with', 'the', 'a', 'sauce', 'paste', 'powder', 'flakes', 'leaves', 'seeds',
  'juice', 'zest', 'stock', 'cube', 'cubes', 'pieces', 'tin', 'tins', 'can', 'jar', 'pack', 'bunch',
]);

/** Plural and singular say the same thing: potatoes and potato, limes and lime. */
function stem(word: string): string {
  if (/(oes|ches|shes|sses|xes)$/.test(word)) return word.slice(0, -2);
  if (word.length > 3 && word.endsWith('s') && !word.endsWith('ss')) return word.slice(0, -1);
  return word;
}

function words(text: string): string[] {
  return (text.toLowerCase().match(/[\p{L}’']+/gu) ?? []).map(stem);
}

/**
 * The ingredients a step mentions, so they can show under it. Recipes don't record which step uses what,
 * so this goes by the names in the step's text. Lines that couldn't be read are left out.
 */
export function stepIngredients(step: string, lines: IngredientLine[]): IngredientLine[] {
  const inStep = words(step);
  const said = new Set(inStep);
  const phrase = ` ${inStep.join(' ')} `;
  return lines.filter((line) => {
    if (line.needsCheck || !line.name) return false;
    const name = words(line.name);
    if (name.length === 0) return false;
    if (phrase.includes(` ${name.join(' ')} `)) return true;
    return name.some((w) => !NOT_ENOUGH.has(w) && w.length > 2 && said.has(w));
  });
}

/** An ingredient line with its scaled amount, or the swap chosen for this cook, or as typed if unread. */
export function ingredientText(line: IngredientLine, factor: number): string {
  if (line.needsCheck || !line.name) return line.text;
  if (line.swap) return `${line.swap.name} (instead of ${line.name})`;
  const amount = formatAmount(line, factor);
  return [amount, line.name].filter(Boolean).join(' ') + (line.preparation ? `, ${line.preparation}` : '');
}
