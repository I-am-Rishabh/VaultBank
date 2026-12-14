import type { AxiosAdapter, AxiosResponse, InternalAxiosRequestConfig } from 'axios';
import { AxiosError } from 'axios';
import { beforeEach, describe, expect, it } from 'vitest';
import { createApiClient } from './client';
import { session } from './session';
import type { AuthResponse, User } from './types';

const user = { id: 1, fullName: 'Test User', role: 'CUSTOMER' } as User;

function auth(n: number): AuthResponse {
  return { tokenType: 'Bearer', accessToken: `access-${n}`, accessTokenExpiresAt: '', refreshToken: `refresh-${n}`,
    refreshTokenExpiresAt: '', user };
}

function respond(config: InternalAxiosRequestConfig, status: number, data: unknown): Promise<AxiosResponse> {
  const response = { data, status, statusText: String(status), headers: {}, config } as AxiosResponse;
  if (status >= 400) {
    return Promise.reject(new AxiosError('failed', String(status), config, undefined, response));
  }
  return Promise.resolve(response);
}

/**
 * A fake backend: /accounts needs the CURRENT access token, /auth/refresh rotates tokens and,
 * like the real one, treats a reused refresh token as theft.
 */
function fakeBackend() {
  const state = { refreshCalls: 0, validAccess: 'access-1', validRefresh: 'refresh-0', revoked: false, seen: [] as string[] };
  const adapter: AxiosAdapter = async (config) => {
    if (config.url === '/auth/refresh') {
      state.refreshCalls++;
      const { refreshToken } = JSON.parse(config.data as string) as { refreshToken: string };
      if (refreshToken !== state.validRefresh) {
        state.revoked = true;
        return respond(config, 401, { message: 'reuse detected' });
      }
      await new Promise((r) => setTimeout(r, 10)); // let the other 401s pile up meanwhile
      const next = auth(state.refreshCalls);
      state.validAccess = next.accessToken;
      state.validRefresh = next.refreshToken;
      return respond(config, 200, next);
    }
    const header = String(config.headers.Authorization ?? '');
    state.seen.push(`${config.url} ${header} ${String(config.headers['Idempotency-Key'] ?? '')}`.trim());
    return header === `Bearer ${state.validAccess}` ? respond(config, 200, { ok: true }) : respond(config, 401, {});
  };
  return { state, adapter };
}

describe('api client token refresh', () => {
  beforeEach(() => {
    localStorage.clear();
    session.start({ ...auth(0), accessToken: 'expired' });
  });

  it('refreshes ONCE for many concurrent 401s, then retries every request', async () => {
    const { state, adapter } = fakeBackend();
    const { api } = createApiClient({ baseURL: '', adapter });

    const results = await Promise.all(Array.from({ length: 5 }, () => api.get('/accounts')));

    expect(results.every((r) => r.status === 200)).toBe(true);
    expect(state.refreshCalls).toBe(1);
    expect(state.revoked).toBe(false);
    expect(session.accessToken()).toBe('access-1');
    expect(session.refreshToken()).toBe('refresh-1');
  });

  it('retries a payment with the same Idempotency-Key', async () => {
    const { state, adapter } = fakeBackend();
    const { api } = createApiClient({ baseURL: '', adapter });

    await api.post('/transactions/deposit', {}, { headers: { 'Idempotency-Key': 'key-123' } });

    expect(state.seen).toEqual(['/transactions/deposit Bearer expired key-123', '/transactions/deposit Bearer access-1 key-123']);
  });

  it('ends the session when the refresh token is rejected', async () => {
    const { state, adapter } = fakeBackend();
    state.validRefresh = 'something-else';
    const { api } = createApiClient({ baseURL: '', adapter });

    await expect(api.get('/accounts')).rejects.toMatchObject({ response: { status: 401 } });
    expect(session.accessToken()).toBeNull();
    expect(session.refreshToken()).toBeNull();
  });

  it('does not try to refresh for the auth endpoints themselves', async () => {
    const { state, adapter } = fakeBackend();
    const { api } = createApiClient({ baseURL: '', adapter });

    await expect(api.get('/accounts', { skipAuthRefresh: true })).rejects.toBeInstanceOf(AxiosError);
    expect(state.refreshCalls).toBe(0);
  });
});
