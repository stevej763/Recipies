import { describe, expect, it } from 'vitest';
import { formatAmount } from './amounts';

const a = (quantity: number | null, unit: string | null = null, quantityMax: number | null = null) => ({
  quantity,
  unit,
  quantityMax,
});

describe('formatAmount at the recipe’s own portions', () => {
  it.each([
    [a(12, 'g'), '12g'],
    [a(2.5, 'g'), '2.5g'],
    [a(600, 'g'), '600g'],
    [a(0.5, 'kg'), '0.5kg'],
    [a(500, 'ml'), '500ml'],
    [a(1, 'l'), '1 litre'],
    [a(1.5, 'l'), '1.5 litres'],
    [a(1.5, 'tbsp'), '1½ tbsp'],
    [a(0.3333, 'tsp'), '⅓ tsp'],
    [a(0.6667, 'cup'), '⅔ cup'],
    [a(0.4, 'tsp'), '0.4 tsp'],
    [a(8), '8'],
    [a(1, 'clove'), '1 clove'],
    [a(4, 'clove'), '4 cloves'],
    [a(2, 'pinch'), '2 pinches'],
    [a(2, 'cup'), '2 cups'],
    [a(1, 'tin'), '1 tin'],
    [a(2, 'fl oz'), '2 fl oz'],
    [a(2, 'clove', 3), '2–3 cloves'],
    [a(null), ''],
  ])('%o → %s', (amount, text) => {
    expect(formatAmount(amount)).toBe(text);
  });
});

describe('formatAmount scaled', () => {
  it.each([
    // Weights and volumes: halves under 10, whole numbers under 100, then fives.
    [a(600, 'g'), 0.5, '300g'],
    [a(30, 'g'), 0.5, '15g'],
    [a(7, 'g'), 0.5, '3.5g'],
    [a(150, 'g'), 1.5, '225g'],
    [a(1000, 'g'), 1 / 3, '335g'],
    [a(12, 'g'), 1 / 3, '4g'],
    [a(5, 'g'), 1 / 3, '1.5g'],
    [a(1, 'g'), 0.25, '0.5g'],
    [a(26, 'ml'), 1.5, '39ml'],
    // Over 1000 moves up to kilograms or litres, to the nearest 0.05.
    [a(600, 'g'), 2, '1.2kg'],
    [a(400, 'ml'), 3, '1.2 litres'],
    [a(250, 'g'), 5, '1.25kg'],
    [a(1, 'kg'), 2, '2kg'],
    // Under 1 kilogram or litre moves down to grams or millilitres.
    [a(0.5, 'kg'), 1.5, '750g'],
    [a(1.5, 'l'), 0.5, '750ml'],
    // Spoons, cups and counted things: the nearest quarter or third, at least a quarter, whole from 10.
    [a(3, 'tbsp'), 0.5, '1½ tbsp'],
    [a(1, 'tbsp'), 0.5, '½ tbsp'],
    [a(1, 'tsp'), 1 / 3, '⅓ tsp'],
    [a(2, 'tsp'), 1 / 3, '⅔ tsp'],
    [a(1, 'tsp'), 0.1, '¼ tsp'],
    [a(8), 0.75, '6'],
    [a(1), 0.5, '½'],
    [a(3), 1.5, '4½'],
    [a(12), 1.5, '18'],
    [a(7), 1.5, '11'],
    [a(2, 'clove'), 0.5, '1 clove'],
    [a(2, 'tin'), 1.5, '3 tins'],
    [a(0.5, 'tsp'), 0.5, '¼ tsp'],
    // Ranges scale both ends.
    [a(2, 'clove', 3), 2, '4–6 cloves'],
    [a(100, 'g', 150), 2, '200–300g'],
    // No amount stays no amount.
    [a(null), 2, ''],
  ])('%o × %d → %s', (amount, factor, text) => {
    expect(formatAmount(amount, factor)).toBe(text);
  });
});
