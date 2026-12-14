import { isAxiosError } from 'axios';
import { useEffect, useState } from 'react';
import type { ReactNode } from 'react';
import { api } from '../api/client';
import { Spinner } from './ui';

/** Show the "waking up" screen only if the API has not answered within this time. */
const SLOW_AFTER_MS = 2_500;
/** A sleeping free-tier server takes minutes to start, and its host holds the request meanwhile. */
const PING_TIMEOUT_MS = 90_000;
const RETRY_EVERY_MS = 5_000;

/** Any HTTP answer below 500 means the API process is up, even if it says "401". */
function apiIsUp(error: unknown): boolean {
  return isAxiosError(error) && error.response !== undefined && error.response.status < 500;
}

/**
 * Waits until the API answers before mounting the app.
 *
 * The public demo runs on a free plan that stops the backend after 15 idle minutes, and a cold start
 * takes a few minutes. Without this gate, the app would restore the session against a sleeping
 * server, time out, sign the visitor out and show errors. With it, a visitor sees what is happening.
 * When the API is already up (always, in development), it costs one fast request and shows nothing.
 */
export function ServerWakeGate({ children }: { children: ReactNode }) {
  const [state, setState] = useState<'checking' | 'waking' | 'ready'>('checking');
  const [seconds, setSeconds] = useState(0);

  useEffect(() => {
    let cancelled = false;
    const slow = setTimeout(() => setState((s) => (s === 'checking' ? 'waking' : s)), SLOW_AFTER_MS);
    const started = Date.now();
    const clock = setInterval(() => setSeconds(Math.floor((Date.now() - started) / 1000)), 1000);

    void (async () => {
      while (!cancelled) {
        try {
          await api.get('/system/info', { timeout: PING_TIMEOUT_MS, skipAuthRefresh: true });
          break;
        } catch (error) {
          if (apiIsUp(error)) break;
          await new Promise((resolve) => setTimeout(resolve, RETRY_EVERY_MS));
        }
      }
      if (!cancelled) setState('ready');
    })();

    return () => {
      cancelled = true;
      clearTimeout(slow);
      clearInterval(clock);
    };
  }, []);

  if (state === 'ready') return <>{children}</>;
  if (state === 'checking') return null; // usually a few milliseconds: no flash of a spinner

  const elapsed = `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
  return (
    <main className="flex min-h-screen items-center justify-center bg-slate-50 p-6">
      <div className="max-w-md rounded-2xl bg-white p-8 text-center shadow-sm ring-1 ring-slate-200" role="status" aria-live="polite">
        <img src="/vault.svg" alt="" className="mx-auto mb-4 h-12 w-12" />
        <h1 className="text-lg font-semibold text-slate-900">Waking up the VaultBank server…</h1>
        <p className="mt-2 text-sm text-slate-600">
          This demo runs on a free hosting plan that puts the server to sleep when nobody is using it.
          Starting it again usually takes <b>3–5 minutes</b>. The app opens by itself as soon as it is ready.
        </p>
        <div className="mt-6 flex items-center justify-center gap-3 text-indigo-600">
          <Spinner className="h-6 w-6" />
          <span className="font-mono text-sm tabular-nums text-slate-500">{elapsed}</span>
        </div>
      </div>
    </main>
  );
}
