import { createContext, useCallback, useContext, useMemo, useRef, useState, type ReactNode } from 'react';
import { useLocation } from 'react-router';
import { Icon } from '../app/icons';
import './toast.css';

type Action = { label: string; run: () => void | Promise<void> };
type Options = { action?: Action; /** Show it on the page about to open, not this one. */ next?: boolean };
type Toast = { id: number; message: string; action?: Action; path?: string };

const ToastContext = createContext<(message: string, options?: Options) => void>(() => {});

/**
 * One message at a time, read out by screen readers. It stays until dismissed, replaced or the user
 * moves to another page, so a message with a button never disappears before it can be used.
 */
export function ToastProvider({ children }: { children: ReactNode }) {
  const [toast, setToast] = useState<Toast | null>(null);
  const { pathname } = useLocation();
  const [seenPath, setSeenPath] = useState(pathname);
  const nextId = useRef(1);

  // On moving page: a message meant for the next page attaches to it; any other goes.
  // Adjusting state while rendering, as React suggests, rather than in an effect.
  if (pathname !== seenPath) {
    setSeenPath(pathname);
    if (toast) {
      setToast(toast.path === undefined ? { ...toast, path: pathname } : toast.path === pathname ? toast : null);
    }
  }

  const show = useCallback(
    (message: string, options: Options = {}) => {
      setToast({
        id: nextId.current++,
        message,
        action: options.action,
        path: options.next ? undefined : pathname,
      });
    },
    [pathname],
  );

  const value = useMemo(() => show, [show]);

  return (
    <ToastContext.Provider value={value}>
      {children}
      <div className="toast-region" role="status" aria-live="polite">
        {toast && (
          <div className="toast" key={toast.id}>
            <span className="toast-message">{toast.message}</span>
            {toast.action && (
              <button
                type="button"
                className="toast-action"
                onClick={() => {
                  const action = toast.action!;
                  setToast(null);
                  void action.run();
                }}
              >
                {toast.action.label}
              </button>
            )}
            <button type="button" className="toast-dismiss" aria-label="Dismiss" onClick={() => setToast(null)}>
              <Icon name="close" size={20} />
            </button>
          </div>
        )}
      </div>
    </ToastContext.Provider>
  );
}

export function useToast() {
  return useContext(ToastContext);
}
