import { createBrowserRouter, type RouteObject } from 'react-router';
import { AppShell } from './AppShell';
import { ViewerShell } from './ViewerShell';
import { RequireUnlock } from '../features/session/RequireUnlock';
import { StartPage } from '../features/session/StartPage';
import { ReadOnlyProvider } from '../features/session/readOnly';
import { RecipesPage } from '../features/recipe/RecipesPage';
import { RecipePage } from '../features/recipe/RecipePage';
import { CheckRecipePage, EditRecipePage, NewRecipePage } from '../features/recipe/RecipeFormPage';
import { MarkPhotoPage } from '../features/importing/MarkPhotoPage';
import { CookLogPage } from '../features/cooking/CookLogPage';
import { CookModePage } from '../features/cooking/CookModePage';
import { ListPage } from '../features/shopping/ListPage';
import { CupboardPage } from '../features/cupboard/CupboardPage';
import { SettingsPage } from '../features/settings/SettingsPage';

export const routes: RouteObject[] = [
  { path: 'start', element: <StartPage /> },
  // The read-only view, open to anyone: the recipes and cooking from them.
  {
    path: 'view/recipes/:id/cook',
    element: (
      <ReadOnlyProvider value={true}>
        <CookModePage />
      </ReadOnlyProvider>
    ),
  },
  {
    path: 'view',
    element: <ViewerShell />,
    children: [
      { index: true, element: <RecipesPage /> },
      { path: 'recipes/:id', element: <RecipePage /> },
    ],
  },
  {
    element: <RequireUnlock />,
    children: [
      // Cook mode fills the screen, so it sits outside the navigation.
      { path: 'recipes/:id/cook', element: <CookModePage /> },
      {
        element: <AppShell />,
        children: [
          { index: true, element: <RecipesPage /> },
          { path: 'recipes/new', element: <NewRecipePage /> },
          { path: 'recipes/new/photo', element: <MarkPhotoPage /> },
          { path: 'recipes/:id', element: <RecipePage /> },
          { path: 'recipes/:id/edit', element: <EditRecipePage /> },
          { path: 'recipes/:id/cooks/:cookId', element: <CookLogPage /> },
          { path: 'imports/:id', element: <CheckRecipePage /> },
          { path: 'list', element: <ListPage /> },
          { path: 'cupboard', element: <CupboardPage /> },
          { path: 'settings', element: <SettingsPage /> },
        ],
      },
    ],
  },
];

export const createRouter = () => createBrowserRouter(routes);
