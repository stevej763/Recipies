import { useEffect, useState } from 'react';

/** `asleep` means the screen may sleep: no Screen Wake Lock here (such as iPhone home screen apps before iOS 18.4), or it was refused. */
export type WakeState = 'asking' | 'on' | 'asleep';

/**
 * Keeps the screen on while the calling screen is open. The browser lets go of the lock whenever the
 * page goes to the background, so it asks again each time the page comes back to the front.
 */
export function useScreenOn(): WakeState {
  const supported = typeof navigator !== 'undefined' && 'wakeLock' in navigator && !!navigator.wakeLock;
  const [state, setState] = useState<WakeState>(supported ? 'asking' : 'asleep');

  useEffect(() => {
    if (!supported) return;
    let lock: WakeLockSentinel | null = null;
    let asking = false;
    let stopped = false;

    async function ask() {
      if (stopped || asking || document.visibilityState !== 'visible' || (lock && !lock.released)) return;
      asking = true;
      try {
        const got = await navigator.wakeLock.request('screen');
        if (stopped) {
          void got.release();
          return;
        }
        lock = got;
        setState('on');
      } catch {
        if (!stopped) setState('asleep');
      } finally {
        asking = false;
      }
    }

    const onVisible = () => void ask();
    document.addEventListener('visibilitychange', onVisible);
    void ask();
    return () => {
      stopped = true;
      document.removeEventListener('visibilitychange', onVisible);
      void lock?.release().catch(() => {});
    };
  }, [supported]);

  return state;
}
