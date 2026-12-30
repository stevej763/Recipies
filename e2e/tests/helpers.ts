import { randomUUID } from 'node:crypto';
import type { BrowserContext, Page } from '@playwright/test';

export const PASSWORD = 'correct horse battery';

export function newEmail() {
  return `e2e-${randomUUID()}@example.com`;
}

async function csrf(context: BrowserContext, page: Page) {
  await page.request.get('/api/health');
  return (await context.cookies()).find((c) => c.name === 'XSRF-TOKEN')!.value;
}

/** Creates a new account through the API and leaves this browser signed in to it. */
export async function signUpViaApi(page: Page, email = newEmail(), password = PASSWORD) {
  const token = await csrf(page.context(), page);
  const res = await page.request.post('/api/auth/signup', {
    data: { email, password },
    headers: { 'X-XSRF-TOKEN': token },
  });
  if (res.status() !== 201) throw new Error(`Sign-up failed: ${res.status()} ${await res.text()}`);
  return email;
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
