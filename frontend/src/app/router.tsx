import { createBrowserRouter, type RouteObject } from 'react-router';
import { AppShell } from './AppShell';
import { RequireSignIn } from '../features/auth/RequireSignIn';
import { SignInPage } from '../features/auth/SignInPage';
import { SignUpPage } from '../features/auth/SignUpPage';
import { RecipesPage } from '../features/recipe/RecipesPage';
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
          { path: 'list', element: <ListPage /> },
          { path: 'cupboard', element: <CupboardPage /> },
          { path: 'settings', element: <SettingsPage /> },
        ],
      },
    ],
  },
];

export const createRouter = () => createBrowserRouter(routes);
