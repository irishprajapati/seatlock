import { useEffect, useState } from 'react';

/** Re-renders once per interval so countdowns and "expired" flags stay live. */
export function useNow(intervalMs = 1000): number {
  const [now, setNow] = useState(() => Date.now());

  useEffect(() => {
    const id = window.setInterval(() => setNow(Date.now()), intervalMs);
    return () => window.clearInterval(id);
  }, [intervalMs]);

  return now;
}

/** Seconds left until an ISO timestamp, never negative. */
export function secondsUntil(isoTimestamp: string | null | undefined, now: number): number {
  if (!isoTimestamp) return 0;
  return Math.max(0, Math.floor((new Date(isoTimestamp).getTime() - now) / 1000));
}
