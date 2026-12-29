import type { IngredientLine } from './api';

/** "50 min", "1 hr 20 min" or "" from preparation and cooking minutes. */
export function timeText(prepMinutes?: number | null, cookMinutes?: number | null): string {
  const total = (prepMinutes ?? 0) + (cookMinutes ?? 0);
  if (total <= 0) return '';
  if (total < 60) return `${total} min`;
  const hours = Math.floor(total / 60);
  const minutes = total % 60;
  return `${hours} hr${minutes ? ` ${minutes} min` : ''}`;
}

/** "Not made yet", "Made once, last on 2 Dec", "Made twice, …", "Made 5 times, …". */
export function madeText(timesMade: number, lastMadeOn?: string | null, today = new Date()): string {
  if (!timesMade) return 'Not made yet';
  const count = timesMade === 1 ? 'once' : timesMade === 2 ? 'twice' : `${timesMade} times`;
  return lastMadeOn ? `Made ${count}, last on ${shortDate(lastMadeOn, today)}` : `Made ${count}`;
}

/** "2 Dec" this year, "2 Dec 2025" otherwise. `isoDate` is a plain date such as 2026-12-02. */
export function shortDate(isoDate: string, today = new Date()): string {
  const [year, month, day] = isoDate.split('-').map(Number) as [number, number, number];
  const date = new Date(Date.UTC(year, month - 1, day));
  const options: Intl.DateTimeFormatOptions = { day: 'numeric', month: 'short', timeZone: 'UTC' };
  if (year !== today.getFullYear()) options.year = 'numeric';
  return new Intl.DateTimeFormat('en-GB', options).format(date).replace('Sept', 'Sep');
}

/** Puts saved lines back into the one-per-line box, with "Heading:" lines where a section starts. */
export function ingredientsToText(lines: IngredientLine[]): string {
  const out: string[] = [];
  let section: string | null = null;
  for (const line of lines) {
    const next = line.section ?? null;
    if (next && next !== section) out.push(`${next}:`);
    section = next;
    out.push(line.text);
  }
  return out.join('\n');
}

/** Splits a box of text into lines, dropping blank ones. */
export function toLines(text: string): string[] {
  return text
    .split('\n')
    .map((line) => line.trim())
    .filter(Boolean);
}

/** Splits "Weeknight, freezer" into tags. */
export function toTags(text: string): string[] {
  return text
    .split(',')
    .map((tag) => tag.trim())
    .filter(Boolean);
}

/** The site's name for a source link, e.g. "bbcgoodfood.com". */
export function siteName(url: string): string {
  try {
    return new URL(url).hostname.replace(/^www\./, '');
  } catch {
    return url;
  }
}

/** Groups lines under their section headings, keeping their order. */
export function bySection(lines: IngredientLine[]): { section: string | null; lines: IngredientLine[] }[] {
  const groups: { section: string | null; lines: IngredientLine[] }[] = [];
  for (const line of lines) {
    const section = line.section ?? null;
    const last = groups[groups.length - 1];
    if (last && last.section === section) last.lines.push(line);
    else groups.push({ section, lines: [line] });
  }
  return groups;
}
