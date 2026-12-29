import { Navigate, Outlet, useLocation } from 'react-router';
import { useMe } from './session';

/** Shows the app to a signed-in user, and sends anyone else to sign in, then back here. */
export function RequireSignIn() {
  const me = useMe();
  const location = useLocation();

  if (me.isPending) return null; // usually a few milliseconds; the design asks for no spinner under a second
  if (me.isError) {
    return (
      <p role="alert" className="page-message">
        {me.error.message}
      </p>
    );
  }
  if (!me.data) {
    const next = location.pathname + location.search;
    return <Navigate to={next === '/' ? '/signin' : `/signin?next=${encodeURIComponent(next)}`} replace />;
  }
  return <Outlet />;
}
