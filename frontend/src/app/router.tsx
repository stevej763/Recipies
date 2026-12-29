import { createBrowserRouter, type RouteObject } from 'react-router';
import { AppShell } from './AppShell';
import { RequireSignIn } from '../features/auth/RequireSignIn';
import { SignInPage } from '../features/auth/SignInPage';
import { SignUpPage } from '../features/auth/SignUpPage';
import { RecipesPage } from '../features/recipe/RecipesPage';
import { RecipePage } from '../features/recipe/RecipePage';
import { CheckRecipePage, EditRecipePage, NewRecipePage } from '../features/recipe/RecipeFormPage';
import { CookLogPage } from '../features/cooking/CookLogPage';
import { ListPage } from '../features/shopping/ListPage';
import { CupboardPage } from '../features/cupboard/CupboardPage';
import { SettingsPage } from '../features/settings/SettingsPage';

export const routes: RouteObject[] = [
  { path: 'signin', element: <SignInPage /> },
  { path: 'signup', element: <SignUpPage /> },
  {
    element: <RequireSignIn />,
    children: [
      {
        element: <AppShell />,
        children: [
          { index: true, element: <RecipesPage /> },
          { path: 'recipes/new', element: <NewRecipePage /> },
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
