import { Link, NavLink, Outlet, useLocation } from 'react-router';
import { ToastProvider } from '../components/toast';
import { Icon, type IconName } from './icons';
import './AppShell.css';

type Place = { to: string; icon: IconName; label: string; shortLabel?: string; also?: string[] };

const places: Place[] = [
  { to: '/', icon: 'recipes', label: 'Recipes', also: ['/recipes/', '/imports/'] },
  { to: '/list', icon: 'list', label: 'Shopping list', shortLabel: 'List' },
  { to: '/cupboard', icon: 'cupboard', label: 'Cupboard' },
];

export function AppShell() {
  const { pathname } = useLocation();
  // Recipes stays current on a recipe and its edit screen; "/" alone would match every page.
  const isCurrent = (p: Place) => pathname === p.to || (p.also ?? []).some((prefix) => pathname.startsWith(prefix));
  const link = (p: Place, label: string) => (
    <Link key={p.to} to={p.to} className="nav-item" aria-current={isCurrent(p) ? 'page' : undefined}>
      <Icon name={p.icon} />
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
      aria-label={p.shortLabel ? p.label : undefined}
    >
      <Icon name={p.icon} />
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
