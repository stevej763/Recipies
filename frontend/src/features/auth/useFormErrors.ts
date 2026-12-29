import { useState } from 'react';
import { ApiError } from '../../api/client';

/** Splits an API error into messages beside fields and one message for the whole form. */
export function useFormErrors() {
  const [fields, setFields] = useState<Record<string, string>>({});
  const [form, setForm] = useState<string>();

  return {
    fields,
    form,
    clear() {
      setFields({});
      setForm(undefined);
    },
    show(error: unknown) {
      if (error instanceof ApiError) {
        setFields(error.fieldErrors);
        setForm(Object.keys(error.fieldErrors).length ? undefined : error.message);
      } else {
        setFields({});
        setForm('Something went wrong. Try again.');
      }
    },
    /** Puts focus on the first field with a problem, so it's announced and easy to fix. */
    focusFirst(formElement: HTMLFormElement | null) {
      requestAnimationFrame(() => formElement?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus());
    },
  };
}
