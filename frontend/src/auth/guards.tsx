import { Navigate, Outlet, useLocation } from 'react-router';
import { FullPageSpinner } from '../components/ui';
import { useAuth } from './AuthContext';

/** Signed-in users only; remembers where they were going. */
export function RequireAuth() {
  const { status } = useAuth();
  const location = useLocation();
  if (status === 'restoring') return <FullPageSpinner />;
  if (status === 'signed-out') {
    return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />;
  }
  return <Outlet />;
}

/**
 * Hides admin screens from customers. This is UX only: the real enforcement is the backend,
 * which answers 403 to any non-admin calling /api/v1/admin/**.
 */
export function RequireAdmin() {
  const { user } = useAuth();
  return user?.role === 'ADMIN' ? <Outlet /> : <Navigate to="/" replace />;
}

/** Login/register pages: a signed-in user goes straight to the app. */
export function GuestOnly() {
  const { status } = useAuth();
  if (status === 'restoring') return <FullPageSpinner />;
  return status === 'signed-in' ? <Navigate to="/" replace /> : <Outlet />;
}
