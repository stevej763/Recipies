import { useEffect, useId, useRef, type ReactNode } from 'react';
import { Icon } from '../app/icons';
import './dialog.css';

const FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]), select, textarea, [tabindex]:not([tabindex="-1"])';

/**
 * A pop-up: a sheet from the bottom on phones, a square panel in the middle above that, or with `side` a
 * 440 px panel down the right (ingredient help). Focus stays inside while it is open, Escape closes it,
 * and focus goes back to whatever opened it.
 */
export function Dialog({
  title,
  intro,
  side = false,
  onClose,
  children,
}: {
  title: string;
  /** A line under the title, such as what an ingredient is. */
  intro?: ReactNode;
  side?: boolean;
  onClose: () => void;
  children: ReactNode;
}) {
  const panel = useRef<HTMLElement>(null);
  const titleId = useId();
  const close = useRef(onClose);
  useEffect(() => {
    close.current = onClose;
  });

  useEffect(() => {
    const opener = document.activeElement as HTMLElement | null;
    // Focus goes to the first thing to do, rather than to Close.
    const items = [...(panel.current?.querySelectorAll<HTMLElement>(FOCUSABLE) ?? [])];
    const first = items.find((el) => !el.classList.contains('dialog-close')) ?? items[0];
    (first ?? panel.current)?.focus();
    return () => {
      if (opener && document.contains(opener)) opener.focus();
    };
  }, []);

  function onKeyDown(event: React.KeyboardEvent) {
    if (event.key === 'Escape') {
      event.stopPropagation();
      close.current();
      return;
    }
    if (event.key !== 'Tab' || !panel.current) return;
    const items = [...panel.current.querySelectorAll<HTMLElement>(FOCUSABLE)];
    if (items.length === 0) return;
    const first = items[0]!;
    const last = items[items.length - 1]!;
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first.focus();
    }
  }

  return (
    <div className={side ? 'dialog-layer dialog-layer-side' : 'dialog-layer'} onKeyDown={onKeyDown}>
      <button type="button" tabIndex={-1} aria-hidden="true" className="dialog-backdrop" onClick={() => close.current()} />
      <section ref={panel} role="dialog" aria-modal="true" aria-labelledby={titleId} className="dialog" tabIndex={-1}>
        <div className="dialog-head">
          <div>
            <h1 id={titleId} className="dialog-title">
              {title}
            </h1>
            {intro && <p className="muted dialog-intro">{intro}</p>}
          </div>
          <button type="button" className="tint-button dialog-close" aria-label="Close" onClick={() => close.current()}>
            <Icon name="close" size={22} />
          </button>
        </div>
        {children}
      </section>
    </div>
  );
}
