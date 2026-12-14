import type { AuthResponse, User } from './types';

/**
 * Where the tokens live.
 * - Access token: in memory only. Short-lived (15 min) and never written anywhere XSS-readable at rest.
 * - Refresh token: localStorage, so a page reload keeps the user signed in. It is rotated on every
 *   use and the backend revokes the whole session if an old one is replayed, which limits the damage
 *   if one leaks. (The stronger option, an httpOnly SameSite cookie set by the backend, would remove
 *   it from JavaScript entirely; see the README.)
 */
const REFRESH_TOKEN_KEY = 'vaultbank.refreshToken';

type SessionListener = (user: User | null) => void;

let accessToken: string | null = null;
let currentUser: User | null = null;
const listeners = new Set<SessionListener>();

function notify() {
  listeners.forEach((listener) => listener(currentUser));
}

export const session = {
  accessToken: () => accessToken,
  user: () => currentUser,
  refreshToken: () => localStorage.getItem(REFRESH_TOKEN_KEY),

  /** Called after login, register and every refresh. */
  start(auth: AuthResponse) {
    accessToken = auth.accessToken;
    currentUser = auth.user;
    localStorage.setItem(REFRESH_TOKEN_KEY, auth.refreshToken);
    notify();
  },

  /** Logout, or the refresh token was rejected: forget everything. */
  end() {
    accessToken = null;
    currentUser = null;
    localStorage.removeItem(REFRESH_TOKEN_KEY);
    notify();
  },

  subscribe(listener: SessionListener): () => void {
    listeners.add(listener);
    return () => listeners.delete(listener);
  },
};
