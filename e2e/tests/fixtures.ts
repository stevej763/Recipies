import { test as base } from '@playwright/test';
import { resetHousehold } from './helpers';

export { expect } from '@playwright/test';

/** Every test starts from an empty household with no PIN, so tests can't see each other's recipes or lists. */
export const test = base.extend<{ freshHousehold: void }>({
  freshHousehold: [
    // eslint-disable-next-line no-empty-pattern
    async ({}, use) => {
      resetHousehold();
      await use();
    },
    { auto: true },
  ],
});
