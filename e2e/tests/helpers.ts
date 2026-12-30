import { execFileSync } from 'node:child_process';
import type { BrowserContext, Page } from '@playwright/test';

/** The PIN the tests choose for the household. */
export const PIN = '2468';

/**
 * Empties the one household, as a fresh account used to be, by running SQL in the app's Postgres container.
 * It deletes everything the household owns, so E2E_POSTGRES_CONTAINER must name a throwaway database's
 * container: there is no default.
 */
export function resetHousehold() {
  const container = process.env.E2E_POSTGRES_CONTAINER;
  if (!container) {
    throw new Error('Set E2E_POSTGRES_CONTAINER to the throwaway Postgres container the app under test uses.');
  }
  const sql = `
    begin;
    create temporary table home on commit drop as select id from household;
    delete from recipe;
    delete from shopping_list;
    delete from household;
    insert into household (id, name) select id, 'Home' from home;
    delete from spring_session;
    commit;`;
  execFileSync('docker', ['exec', '-i', container, 'psql', '-q', '-v', 'ON_ERROR_STOP=1', '-U', 'recipes', '-d', 'recipes'], {
    input: sql,
  });
}

async function csrf(context: BrowserContext, page: Page) {
  await page.request.get('/api/health');
  return (await context.cookies()).find((c) => c.name === 'XSRF-TOKEN')!.value;
}

/** Unlocks this browser through the API, choosing the PIN first if nobody has yet. */
export async function unlockViaApi(page: Page) {
  const token = await csrf(page.context(), page);
  const headers = { 'X-XSRF-TOKEN': token };
  let res = await page.request.post('/api/session/pin', { data: { pin: PIN }, headers });
  if (res.status() === 409) res = await page.request.post('/api/session/unlock', { data: { pin: PIN }, headers });
  if (res.status() !== 200) throw new Error(`Unlocking failed: ${res.status()} ${await res.text()}`);
}

/** Sends a change to the API as this browser, with its CSRF token. */
export async function apiPost(page: Page, path: string, data: unknown) {
  const token = await csrf(page.context(), page);
  const res = await page.request.post(path, { data, headers: { 'X-XSRF-TOKEN': token } });
  if (!res.ok()) throw new Error(`${path} failed: ${res.status()} ${await res.text()}`);
  return res.json();
}

/** Changes something through the API as this browser, with its CSRF token. */
export async function apiPatch(page: Page, path: string, data: unknown) {
  const token = await csrf(page.context(), page);
  const res = await page.request.patch(path, { data, headers: { 'X-XSRF-TOKEN': token } });
  if (!res.ok()) throw new Error(`${path} failed: ${res.status()} ${await res.text()}`);
  return res.json();
}

/** Uploads a file as multipart/form-data, as the app's photo picker does. */
export async function apiUpload(page: Page, path: string, file: { name: string; mimeType: string; buffer: Buffer }) {
  const token = await csrf(page.context(), page);
  return page.request.post(path, { multipart: { file }, headers: { 'X-XSRF-TOKEN': token } });
}

/** A two-column recipe page drawn by the browser, as a JPEG, slightly turned as a hand-held photo is. */
export async function recipePage(page: Page): Promise<Buffer> {
  const dataUrl = await page.evaluate(() => {
    const canvas = document.createElement('canvas');
    canvas.width = 1200;
    canvas.height = 1500;
    const g = canvas.getContext('2d')!;
    g.fillStyle = '#77746e';
    g.fillRect(0, 0, 1200, 1500);
    g.translate(600, 750);
    g.rotate(-0.015);
    g.translate(-600, -750);
    g.fillStyle = '#fffefa';
    g.fillRect(40, 40, 1120, 1420);
    g.fillStyle = '#222222';
    g.font = '64px Georgia, serif';
    g.fillText('Halloumi traybake', 100, 170);
    g.font = '36px Georgia, serif';
    g.fillText('Serves 4', 100, 250);
    ['2 blocks halloumi', '3 red peppers', '1 red onion', '2 tins butter beans', '½ tsp dried oregano'].forEach((t, i) =>
      g.fillText(t, 100, 360 + i * 60),
    );
    ['Slice everything and toss', 'with the oregano.', '', 'Roast at 200°C for', '30 minutes.'].forEach((t, i) =>
      g.fillText(t, 640, 360 + i * 60),
    );
    return canvas.toDataURL('image/jpeg', 0.9);
  });
  return Buffer.from(dataUrl.split(',')[1]!, 'base64');
}
