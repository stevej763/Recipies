import { describe, expect, it } from 'vitest';
import { bySection, ingredientsToText, madeText, shortDate, timeText, toLines, toTags } from './text';
import type { IngredientLine } from './api';

const line = (text: string, section?: string): IngredientLine => ({
  id: text,
  text,
  section,
  optional: false,
  needsCheck: false,
  inCupboard: false,
  inGuide: false,
});

describe('recipe text', () => {
  it('adds up the time', () => {
    expect(timeText(10, 40)).toBe('50 min');
    expect(timeText(null, 80)).toBe('1 hr 20 min');
    expect(timeText(60, 60)).toBe('2 hr');
    expect(timeText(null, null)).toBe('');
  });

  it('says how often a recipe was made', () => {
    const today = new Date(2026, 11, 29);
    expect(madeText(0)).toBe('Not made yet');
    expect(madeText(1, '2026-12-14', today)).toBe('Made once, last on 14 Dec');
    expect(madeText(2, '2026-12-02', today)).toBe('Made twice, last on 2 Dec');
    expect(madeText(5, '2025-11-23', today)).toBe('Made 5 times, last on 23 Nov 2025');
    expect(shortDate('2026-09-01', today)).toBe('1 Sep');
  });

  it('puts sections back as heading lines', () => {
    const lines = [line('8 chicken thighs'), line('3 tbsp gochujang', 'For the sauce'), line('1 tbsp honey', 'For the sauce')];
    expect(ingredientsToText(lines)).toBe('8 chicken thighs\nFor the sauce:\n3 tbsp gochujang\n1 tbsp honey');
    expect(bySection(lines).map((g) => [g.section, g.lines.length])).toEqual([
      [null, 1],
      ['For the sauce', 2],
    ]);
  });

  it('splits boxes into lines and tags', () => {
    expect(toLines(' 2 eggs \n\n  \n1 lemon')).toEqual(['2 eggs', '1 lemon']);
    expect(toTags('Weeknight, freezer,, ')).toEqual(['Weeknight', 'freezer']);
  });
});
