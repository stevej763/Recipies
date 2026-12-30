import '@testing-library/jest-dom/vitest';
import 'fake-indexeddb/auto';
import { cleanup } from '@testing-library/react';
import { afterEach, vi } from 'vitest';
import { forgetPhoneCopy } from '../offline/phone';

afterEach(async () => {
  cleanup();
  await forgetPhoneCopy();
  vi.unstubAllGlobals();
  sessionStorage.clear();
  localStorage.clear();
  document.cookie.split('; ').forEach((c) => {
    document.cookie = `${c.split('=')[0]}=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/`;
  });
});
