import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { isAxiosError } from 'axios';
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { RouterProvider } from 'react-router';
import { AuthProvider } from './auth/AuthContext';
import { ServerWakeGate } from './components/ServerWakeGate';
import './index.css';
import { router } from './router';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      refetchOnWindowFocus: true,
      // Retry network blips, but never a 4xx: a 404 or 403 will not fix itself
      retry: (failures, error) =>
        failures < 2 && !(isAxiosError(error) && (error.response?.status ?? 500) < 500),
    },
    // Money-moving calls are never retried automatically. A retry by the user reuses the same
    // Idempotency-Key, so it is safe; a silent automatic retry would only hide problems.
    mutations: { retry: false },
  },
});

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      {/* Before AuthProvider: restoring the session needs a server that is awake */}
      <ServerWakeGate>
        <AuthProvider>
          <RouterProvider router={router} />
        </AuthProvider>
      </ServerWakeGate>
    </QueryClientProvider>
  </StrictMode>,
);
