import { describe, expect, it } from 'vitest';
import type { IngredientLine } from '../recipe/api';
import { ingredientText, stepIngredients } from './steps';

let n = 0;
const line = (name: string, extra: Partial<IngredientLine> = {}): IngredientLine => ({
  id: `l${++n}`,
  text: name,
  name,
  inCupboard: false,
  inGuide: false,
  needsCheck: false,
  optional: false,
  ...extra,
});

const thighs = line('chicken thighs', { quantity: 8 });
const sweetPotatoes = line('sweet potatoes', { quantity: 600, unit: 'g' });
const oil = line('olive oil', { quantity: 2, unit: 'tbsp' });
const soy = line('soy sauce', { quantity: 3, unit: 'tbsp' });
const gochujang = line('gochujang', { quantity: 2, unit: 'tbsp' });
const lime = line('lime', { quantity: 1 });
const unread = line('', { text: 'a good glug of something', name: undefined, needsCheck: true });
const lines = [thighs, sweetPotatoes, oil, soy, gochujang, lime, unread];

describe('ingredients for a step', () => {
  it('finds ingredients named in the step, in the order of the ingredient list', () => {
    const found = stepIngredients('Cut the sweet potatoes into chunks. Toss with the chicken and sauce in a large tray.', lines);
    expect(found.map((l) => l.name)).toEqual(['chicken thighs', 'sweet potatoes']);
  });

  it('matches a singular in the step to a plural in the list, and the other way round', () => {
    expect(stepIngredients('Peel the sweet potato.', lines)).toEqual([sweetPotatoes]);
    expect(stepIngredients('Squeeze over the limes.', lines)).toEqual([lime]);
  });

  it('matches the main word of a name, such as the oil in olive oil', () => {
    expect(stepIngredients('Heat the oil in a pan.', lines)).toEqual([oil]);
  });

  it('doesn’t match on describing words or a general word such as sauce', () => {
    expect(stepIngredients('Stir the sauce until sweet and glossy.', lines)).toEqual([]);
  });

  it('matches whole words only, and ignores case', () => {
    expect(stepIngredients('Add the Gochujang.', lines)).toEqual([gochujang]);
    expect(stepIngredients('Sublime.', lines)).toEqual([]);
  });

  it('leaves out lines that couldn’t be read', () => {
    expect(stepIngredients('Add a good glug of something.', lines)).toEqual([]);
  });
});

describe('an ingredient as cook mode shows it', () => {
  it('scales the amount', () => {
    expect(ingredientText(sweetPotatoes, 1)).toBe('600g sweet potatoes');
    expect(ingredientText(thighs, 1.5)).toBe('12 chicken thighs');
    expect(ingredientText(line('onion', { quantity: 1, preparation: 'chopped' }), 1)).toBe('1 onion, chopped');
  });

  it('shows a swap in place of the ingredient', () => {
    const swapped = line('gochujang', { quantity: 2, unit: 'tbsp', swap: { name: 'sriracha', substitutionId: 's1' } });
    expect(ingredientText(swapped, 1)).toBe('sriracha (instead of gochujang)');
  });

  it('shows a line that couldn’t be read as typed', () => {
    expect(ingredientText(unread, 2)).toBe('a good glug of something');
  });
});
