import { useEffect } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Navigate, Outlet, useLocation } from 'react-router';
import { LOCKED_EVENT, sessionKey, useSession } from './session';

/**
 * Shows the full app to an unlocked browser, and sends anyone else to the start screen, then back here. A change
 * refused because the browser is no longer unlocked checks again, which leads there too.
 */
export function RequireUnlock() {
  const session = useSession();
  const location = useLocation();
  const queryClient = useQueryClient();

  useEffect(() => {
    const recheck = () => void queryClient.invalidateQueries({ queryKey: sessionKey });
    window.addEventListener(LOCKED_EVENT, recheck);
    return () => window.removeEventListener(LOCKED_EVENT, recheck);
  }, [queryClient]);

  if (session.isPending) return null; // usually a few milliseconds; the design asks for no spinner under a second
  if (session.isError) {
    return (
      <p role="alert" className="page-message">
        {session.error.message}
      </p>
    );
  }
  if (!session.data.unlocked) {
    const next = location.pathname + location.search;
    return <Navigate to={next === '/' ? '/start' : `/start?next=${encodeURIComponent(next)}`} replace />;
  }
  return <Outlet />;
}
