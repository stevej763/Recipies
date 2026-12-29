import { NavLink, Outlet } from 'react-router';
import { Icon, type IconName } from './icons';
import './AppShell.css';

type Place = { to: string; icon: IconName; label: string; shortLabel?: string; end?: boolean };

const places: Place[] = [
  { to: '/', icon: 'recipes', label: 'Recipes', end: true },
  { to: '/list', icon: 'list', label: 'Shopping list', shortLabel: 'List' },
  { to: '/cupboard', icon: 'cupboard', label: 'Cupboard' },
];

export function AppShell() {
  return (
    <div className="shell">
      <nav className="side-nav" aria-label="Main">
        <div className="side-brand">Recipes</div>
        {places.map((p) => (
          <NavLink key={p.to} to={p.to} end={p.end} className="nav-item">
            <Icon name={p.icon} />
            <span>{p.label}</span>
          </NavLink>
        ))}
        <NavLink to="/settings" className="nav-item nav-settings">
          <Icon name="settings" size={22} />
          <span>Settings</span>
        </NavLink>
      </nav>

      <main className="shell-main">
        <Outlet />
      </main>

      <nav className="tab-nav" aria-label="Main">
        {places.map((p) => (
          <NavLink key={p.to} to={p.to} end={p.end} className="nav-item">
            <Icon name={p.icon} />
            <span>{p.shortLabel ?? p.label}</span>
          </NavLink>
        ))}
      </nav>
    </div>
  );
}
