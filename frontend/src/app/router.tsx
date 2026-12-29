import { createBrowserRouter, type RouteObject } from 'react-router';
import { AppShell } from './AppShell';
import { RecipesPage } from '../features/recipe/RecipesPage';
import { ListPage } from '../features/shopping/ListPage';
import { CupboardPage } from '../features/cupboard/CupboardPage';
import { SettingsPage } from '../features/settings/SettingsPage';

export const routes: RouteObject[] = [
  {
    element: <AppShell />,
    children: [
      { index: true, element: <RecipesPage /> },
      { path: 'list', element: <ListPage /> },
      { path: 'cupboard', element: <CupboardPage /> },
      { path: 'settings', element: <SettingsPage /> },
    ],
  },
];

export const createRouter = () => createBrowserRouter(routes);
