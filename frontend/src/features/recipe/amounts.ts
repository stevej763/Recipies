/** An amount as the API returns it: units are already normalised (g, kg, ml, l, tsp, tbsp, cup, clove…). */
export type Amount = {
  quantity?: number | null;
  quantityMax?: number | null;
  unit?: string | null;
};

const METRIC_SMALL: Record<string, { big: string; factor: number }> = {
  g: { big: 'kg', factor: 1000 },
  ml: { big: 'l', factor: 1000 },
};
const METRIC_BIG: Record<string, string> = { kg: 'g', l: 'ml' };
const NO_PLURAL = new Set(['g', 'kg', 'ml', 'l', 'tsp', 'tbsp', 'oz', 'lb', 'fl oz']);
const ATTACHED = new Set(['g', 'kg', 'ml']);

const FRACTIONS: [number, string][] = [
  [0, ''],
  [1 / 4, '¼'],
  [1 / 3, '⅓'],
  [1 / 2, '½'],
  [2 / 3, '⅔'],
  [3 / 4, '¾'],
  [1, ''],
];

/**
 * The amount to show for an ingredient line, scaled by `factor` (new portions ÷ the recipe's own).
 * At factor 1 the amount shows as written. Scaled amounts are rounded to what a cook can measure;
 * `round` rounds them anyway, for totals on the shopping list.
 */
export function formatAmount(amount: Amount, factor = 1, round = factor !== 1): string {
  const { quantity, quantityMax } = amount;
  if (quantity == null) return '';
  const unit = amount.unit ?? null;
  const scaled = round;
  const isMetric = unit != null && (unit in METRIC_SMALL || unit in METRIC_BIG);

  if (!scaled) {
    return withUnit([quantity, quantityMax], unit, (n) => (isMetric ? decimal(n) : fraction(n, false)));
  }

  if (isMetric) {
    const small = METRIC_BIG[unit] ?? unit;
    const values = [quantity, quantityMax].map((q) =>
      q == null ? null : q * factor * (unit in METRIC_BIG ? METRIC_SMALL[small]!.factor : 1),
    );
    const largest = Math.max(...values.filter((v): v is number => v != null));
    if (largest >= 1000) {
      const big = METRIC_SMALL[small]!;
      return withUnit(
        values.map((v) => (v == null ? null : Math.round((v / big.factor) * 20) / 20)),
        big.big,
        decimal,
      );
    }
    return withUnit(values.map((v) => (v == null ? null : roundMetric(v))), small, decimal);
  }

  return withUnit(
    [quantity, quantityMax].map((q) => (q == null ? null : q * factor)),
    unit,
    (n) => fraction(n, true),
  );
}

function roundMetric(value: number): number {
  if (value < 10) return Math.max(0.5, Math.round(value * 2) / 2);
  if (value < 100) return Math.round(value);
  return Math.round(value / 5) * 5;
}

function decimal(value: number): string {
  return String(Math.round(value * 100) / 100);
}

/** Whole numbers and kitchen fractions. When `snap` is false, a value that isn't a near fraction stays decimal. */
function fraction(value: number, snap: boolean): string {
  if (snap && value >= 10) return String(Math.round(value));
  let whole = Math.floor(value);
  const rest = value - whole;
  let best = FRACTIONS[0]!;
  for (const candidate of FRACTIONS) {
    if (Math.abs(rest - candidate[0]) < Math.abs(rest - best[0])) best = candidate;
  }
  if (!snap && Math.abs(rest - best[0]) > 0.01) return decimal(value);
  if (best[0] === 1) {
    whole += 1;
    best = FRACTIONS[0]!;
  }
  if (snap && whole === 0 && best[1] === '') return '¼';
  return `${whole || ''}${best[1]}` || '0';
}

function withUnit(values: (number | null | undefined)[], unit: string | null, format: (n: number) => string) {
  const [low, high] = values;
  if (low == null) return '';
  const lowText = format(low);
  const highText = high == null ? null : format(high);
  const number = highText && highText !== lowText ? `${lowText}–${highText}` : lowText;
  if (!unit) return number;
  if (ATTACHED.has(unit)) return number + unit;
  const largest = Math.max(low, high ?? low);
  return `${number} ${unitName(unit, largest)}`;
}

function unitName(unit: string, value: number): string {
  if (unit === 'l') return value === 1 ? 'litre' : 'litres';
  if (NO_PLURAL.has(unit) || value <= 1) return unit;
  return /(ch|sh)$/.test(unit) ? `${unit}es` : `${unit}s`;
}
