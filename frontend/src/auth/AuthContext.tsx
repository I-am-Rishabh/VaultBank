import { useQueryClient } from '@tanstack/react-query';
import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import type { ReactNode } from 'react';
import { refreshSession } from '../api/client';
import { authApi } from '../api/endpoints';
import { session } from '../api/session';
import type { RegisterRequest, User } from '../api/types';

type AuthStatus = 'restoring' | 'signed-in' | 'signed-out';

interface AuthContextValue {
  status: AuthStatus;
  user: User | null;
  login: (email: string, password: string) => Promise<User>;
  register: (request: RegisterRequest) => Promise<User>;
  logout: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

/**
 * Restores a session once per page load. Module-level so React StrictMode's double-invoked
 * effect (dev only) cannot fire two refreshes; the second would replay a rotated token.
 */
let restore: Promise<unknown> | null = null;
function restoreOnce(): Promise<unknown> {
  restore ??= session.refreshToken() ? refreshSession().catch(() => session.end()) : Promise.resolve();
  return restore;
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [user, setUser] = useState<User | null>(session.user());
  const [restoring, setRestoring] = useState(true);

  useEffect(() => session.subscribe(setUser), []);

  useEffect(() => {
    let active = true;
    restoreOnce().finally(() => active && setRestoring(false));
    return () => {
      active = false;
    };
  }, []);

  // Signed out (logout, or refresh token rejected): drop every cached query so no data of the
  // previous user can flash on screen for the next one.
  useEffect(() => {
    if (!user) queryClient.clear();
  }, [user, queryClient]);

  const login = useCallback(async (email: string, password: string) => {
    const auth = await authApi.login(email, password);
    session.start(auth);
    return auth.user;
  }, []);

  const register = useCallback(async (request: RegisterRequest) => {
    const auth = await authApi.register(request);
    session.start(auth);
    return auth.user;
  }, []);

  const logout = useCallback(async () => {
    const refreshToken = session.refreshToken();
    session.end(); // locally signed out immediately, even if the network call fails
    if (refreshToken) {
      await authApi.logout(refreshToken).catch(() => undefined);
    }
  }, []);

  const value = useMemo<AuthContextValue>(() => ({
    status: restoring ? 'restoring' : user ? 'signed-in' : 'signed-out',
    user, login, register, logout,
  }), [restoring, user, login, register, logout]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) throw new Error('useAuth must be used inside <AuthProvider>');
  return context;
}
