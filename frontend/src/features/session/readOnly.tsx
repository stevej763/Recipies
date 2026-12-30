import { createContext, useContext } from 'react';

const ReadOnlyContext = createContext(false);

/** Wraps the read-only view: pages inside it hide everything that would change something. */
export const ReadOnlyProvider = ReadOnlyContext.Provider;

export function useReadOnly(): boolean {
  return useContext(ReadOnlyContext);
}

/** Paths to recipe pages, under /view in the read-only view, so moving around stays in it. */
export function useRecipePaths() {
  const readOnly = useReadOnly();
  const at = (path: string) => (readOnly ? (path === '/' ? '/view' : `/view${path}`) : path);
  return {
    readOnly,
    all: at('/'),
    recipe: (id: string) => at(`/recipes/${id}`),
    cook: (id: string, query = '') => at(`/recipes/${id}/cook${query}`),
  };
}
