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
