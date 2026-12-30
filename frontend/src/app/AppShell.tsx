import { useEffect } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Link, NavLink, Outlet, useLocation } from 'react-router';
import { ToastProvider } from '../components/toast';
import { Icon, type IconName } from './icons';
import { thingsLeft, useList } from '../features/shopping/api';
import { startSync } from '../features/shopping/sync';
import './AppShell.css';

type Place = { to: string; icon: IconName; label: string; shortLabel?: string; also?: string[] };

const places: Place[] = [
  { to: '/', icon: 'recipes', label: 'Recipes', also: ['/recipes/', '/imports/'] },
  { to: '/list', icon: 'list', label: 'Shopping list', shortLabel: 'List' },
  { to: '/cupboard', icon: 'cupboard', label: 'Cupboard' },
];

export function AppShell() {
  const { pathname } = useLocation();
  const queryClient = useQueryClient();
  // Shopping list changes made with no signal are sent when the app opens, comes back to the front or reconnects.
  useEffect(() => startSync(queryClient), [queryClient]);
  const left = thingsLeft(useList().data);
  // The count of things left to buy sits on the List tab, as in the design.
  const badge = (p: Place) =>
    p.to === '/list' && left > 0 ? (
      <>
        <span className="nav-count" aria-hidden="true">
          {left}
        </span>
        <span className="visually-hidden">, {left} left</span>
      </>
    ) : null;
  // Recipes stays current on a recipe and its edit screen; "/" alone would match every page.
  const isCurrent = (p: Place) => pathname === p.to || (p.also ?? []).some((prefix) => pathname.startsWith(prefix));
  const link = (p: Place, label: string) => (
    <Link key={p.to} to={p.to} className="nav-item" aria-current={isCurrent(p) ? 'page' : undefined}>
      <span className="nav-icon">
        <Icon name={p.icon} />
        {badge(p)}
      </span>
      <span>{label}</span>
    </Link>
  );
  // The rail is too narrow for "Shopping list", so it shows the short label, as the design does.
  const sideLink = (p: Place) => (
    <Link
      key={p.to}
      to={p.to}
      className="nav-item"
      aria-current={isCurrent(p) ? 'page' : undefined}
      aria-label={p.shortLabel ? p.label + (p.to === '/list' && left > 0 ? `, ${left} left` : '') : undefined}
    >
      <span className="nav-icon">
        <Icon name={p.icon} />
        {badge(p)}
      </span>
      {p.shortLabel ? (
        <>
          <span className="nav-label-full">{p.label}</span>
          <span className="nav-label-short">{p.shortLabel}</span>
        </>
      ) : (
        <span>{p.label}</span>
      )}
    </Link>
  );

  return (
    <ToastProvider>
      <div className="shell">
        <nav className="side-nav" aria-label="Main">
          <div className="side-brand">Recipes</div>
          {places.map(sideLink)}
          <NavLink to="/settings" className="nav-item nav-settings">
            <Icon name="settings" size={22} />
            <span>Settings</span>
          </NavLink>
        </nav>

        <main className="shell-main">
          <Outlet />
        </main>

        <nav className="tab-nav" aria-label="Main">
          {places.map((p) => link(p, p.shortLabel ?? p.label))}
        </nav>
      </div>
    </ToastProvider>
  );
}
