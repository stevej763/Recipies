import { Link, Outlet, useLocation } from 'react-router';
import { ToastProvider } from '../components/toast';
import { ReadOnlyProvider } from '../features/session/readOnly';
import { fullPath } from '../features/session/session';
import './ViewerShell.css';

/** The read-only view: the recipes, and cooking from them, with nothing that changes anything. */
export function ViewerShell() {
  const { pathname, search } = useLocation();
  const back = fullPath(pathname + search);
  return (
    <ReadOnlyProvider value={true}>
      <ToastProvider>
        <div className="viewer">
          <header className="viewer-bar">
            <Link to="/view" className="viewer-brand">
              Recipes
            </Link>
            <Link to={back === '/' ? '/start' : `/start?next=${encodeURIComponent(back)}`} className="link-button">
              Enter PIN
            </Link>
          </header>
          <main className="viewer-main">
            <Outlet />
          </main>
        </div>
      </ToastProvider>
    </ReadOnlyProvider>
  );
}
