import { useState } from 'react';
import { NavLink, Outlet, useNavigate } from 'react-router';
import { useAuth } from '../auth/AuthContext';

const CUSTOMER_NAV = [
  { to: '/', label: 'Dashboard', icon: '◧', end: true },
  { to: '/accounts', label: 'Accounts', icon: '▤' },
  { to: '/transfer', label: 'Transfer', icon: '⇄' },
  { to: '/history', label: 'History', icon: '☰' },
  { to: '/fixed-deposits', label: 'Fixed deposits', icon: '◎' },
  { to: '/loans', label: 'Loans', icon: '◈' },
  { to: '/profile', label: 'Profile & security', icon: '◉' },
];

const ADMIN_NAV = [
  { to: '/admin', label: 'Overview', icon: '◧', end: true },
  { to: '/admin/users', label: 'Users', icon: '◉' },
  { to: '/admin/accounts', label: 'Accounts', icon: '▤' },
  { to: '/admin/transfers', label: 'Transfer reviews', icon: '⇄' },
  { to: '/admin/loans', label: 'Loan reviews', icon: '◈' },
  { to: '/admin/rates', label: 'Rates', icon: '%' },
  { to: '/admin/jobs', label: 'Jobs', icon: '⟳' },
  { to: '/admin/audit', label: 'Audit log', icon: '☰' },
];

function NavItem({ to, label, icon, end, onClick }: { to: string; label: string; icon: string; end?: boolean;
                                                      onClick: () => void }) {
  return (
    <NavLink to={to} end={end} onClick={onClick}
             className={({ isActive }) => `flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition
               ${isActive ? 'bg-indigo-600 text-white' : 'text-slate-300 hover:bg-slate-800 hover:text-white'}`}>
      <span aria-hidden="true" className="w-4 text-center">{icon}</span>
      {label}
    </NavLink>
  );
}

export function AppLayout() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const [menuOpen, setMenuOpen] = useState(false);
  const isAdmin = user?.role === 'ADMIN';
  const nav = isAdmin ? ADMIN_NAV : CUSTOMER_NAV;
  const close = () => setMenuOpen(false);

  async function handleLogout() {
    await logout();
    navigate('/login', { replace: true });
  }

  return (
    <div className="min-h-screen lg:flex">
      <aside className={`${menuOpen ? 'block' : 'hidden'} fixed inset-y-0 left-0 z-30 w-64 flex-col bg-slate-900 p-4
                         lg:static lg:flex`}>
        <div className="mb-8 flex items-center gap-2 px-2">
          <img src="/vault.svg" alt="" className="h-8 w-8" />
          <span className="text-lg font-bold text-white">VaultBank</span>
          {isAdmin && <span className="ml-auto rounded bg-amber-400 px-1.5 py-0.5 text-[10px] font-bold text-slate-900">ADMIN</span>}
        </div>
        <nav className="flex-1 space-y-1" aria-label="Main">
          {nav.map((item) => <NavItem key={item.to} {...item} onClick={close} />)}
        </nav>
        <div className="mt-6 border-t border-slate-800 pt-4">
          <p className="truncate px-2 text-sm font-medium text-white">{user?.fullName}</p>
          <p className="truncate px-2 text-xs text-slate-400">{user?.email}</p>
          <button type="button" onClick={handleLogout}
                  className="mt-3 w-full rounded-lg px-3 py-2 text-left text-sm text-slate-300 hover:bg-slate-800 hover:text-white">
            Sign out
          </button>
        </div>
      </aside>
      {menuOpen && <button type="button" aria-label="Close menu" className="fixed inset-0 z-20 bg-slate-900/40 lg:hidden" onClick={close} />}

      <div className="flex-1">
        <header className="flex items-center gap-3 border-b border-slate-200 bg-white px-4 py-3 lg:hidden">
          <button type="button" onClick={() => setMenuOpen(true)} aria-label="Open menu" className="text-xl text-slate-700">☰</button>
          <span className="font-bold">VaultBank</span>
        </header>
        <main className="mx-auto max-w-7xl p-4 sm:p-6 lg:p-8">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
