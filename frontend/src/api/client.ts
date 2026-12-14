import axios from 'axios';
import type { AxiosAdapter, AxiosError, AxiosInstance, InternalAxiosRequestConfig } from 'axios';
import { session } from './session';
import type { AuthResponse } from './types';

declare module 'axios' {
  interface AxiosRequestConfig {
    /** Do not try to refresh on 401 (auth endpoints themselves). */
    skipAuthRefresh?: boolean;
    /** Set on the retried request so a second 401 does not loop. */
    _retried?: boolean;
  }
}

export interface ApiClient {
  api: AxiosInstance;
  /** Rotates the refresh token. Concurrent callers share ONE request. */
  refreshSession: () => Promise<AuthResponse>;
}

/**
 * Runs fn while holding a lock shared by every tab of this origin (Web Locks API).
 * Two tabs refreshing at once would present the SAME refresh token twice, which the backend
 * treats as theft and answers by revoking the session. With the lock, the second tab waits and
 * then reads the NEW token the first tab stored.
 */
function withCrossTabLock<T>(fn: () => Promise<T>): Promise<T> {
  const locks = typeof navigator !== 'undefined' ? navigator.locks : undefined;
  return locks ? locks.request('vaultbank-token-refresh', fn) : fn();
}

export function createApiClient(options: { baseURL?: string; adapter?: AxiosAdapter } = {}): ApiClient {
  const api = axios.create({
    baseURL: options.baseURL ?? import.meta.env.VITE_API_BASE_URL ?? '/api/v1',
    timeout: 20_000,
    headers: { 'Content-Type': 'application/json' },
    adapter: options.adapter,
  });

  let refreshInFlight: Promise<AuthResponse> | null = null;

  function refreshSession(): Promise<AuthResponse> {
    // Single flight within this tab: ten requests failing with 401 together trigger ONE refresh
    refreshInFlight ??= withCrossTabLock(async () => {
      const refreshToken = session.refreshToken(); // read inside the lock: another tab may have rotated it
      if (!refreshToken) {
        throw new Error('No refresh token');
      }
      const { data } = await api.post<AuthResponse>('/auth/refresh', { refreshToken }, { skipAuthRefresh: true });
      session.start(data);
      return data;
    }).finally(() => {
      refreshInFlight = null;
    });
    return refreshInFlight;
  }

  api.interceptors.request.use((config: InternalAxiosRequestConfig) => {
    const token = session.accessToken();
    if (token && !config.headers.Authorization) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  });

  api.interceptors.response.use(undefined, async (error: AxiosError) => {
    const original = error.config;
    const canRefresh = error.response?.status === 401 && original && !original.skipAuthRefresh
      && !original._retried && session.refreshToken() !== null;
    if (!canRefresh) {
      throw error;
    }
    original._retried = true;
    try {
      const auth = await refreshSession();
      original.headers.Authorization = `Bearer ${auth.accessToken}`;
    } catch {
      session.end(); // refresh token expired or revoked: back to the login page
      throw error;
    }
    return api(original); // the same Idempotency-Key header goes with it, so a retried payment is safe
  });

  return { api, refreshSession };
}

const client = createApiClient();
export const api = client.api;
export const refreshSession = client.refreshSession;
