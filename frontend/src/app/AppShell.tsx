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
  // `spoken` adds ", 4 left" for screen readers, unless the link's own aria-label already says it.
  const badge = (p: Place, spoken: boolean) =>
    p.to === '/list' && left > 0 ? (
      <>
        <span className="nav-count" aria-hidden="true">
          {left}
        </span>
        {spoken && <span className="visually-hidden">, {left} left</span>}
      </>
    ) : null;
  // The label comes first in the page and the icon is drawn above it (AppShell.css), so the words read out
  // start with the words on screen, then the count: "Shopping list, 4 left". Speech control depends on that.
  // The space after the label keeps "Shopping list" and "4" apart as text; flex layout doesn't show it.
  const icon = (p: Place, spoken: boolean) => (
    <span className="nav-icon">
      <Icon name={p.icon} />
      {badge(p, spoken)}
    </span>
  );
  // Recipes stays current on a recipe and its edit screen; "/" alone would match every page.
  const isCurrent = (p: Place) => pathname === p.to || (p.also ?? []).some((prefix) => pathname.startsWith(prefix));
  const link = (p: Place, label: string) => (
    <Link key={p.to} to={p.to} className="nav-item" aria-current={isCurrent(p) ? 'page' : undefined}>
      <span className="nav-label">{label}</span> {icon(p, true)}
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
      {p.shortLabel ? (
        <>
          <span className="nav-label nav-label-full">{p.label}</span>
          <span className="nav-label nav-label-short">{p.shortLabel}</span>
        </>
      ) : (
        <span className="nav-label">{p.label}</span>
      )}{' '}
      {icon(p, !p.shortLabel)}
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
