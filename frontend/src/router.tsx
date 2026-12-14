import type React from 'react';
import { createBrowserRouter } from 'react-router';
import { GuestOnly, RequireAdmin, RequireAuth } from './auth/guards';
import { AppLayout } from './components/AppLayout';
import { AccountsPage } from './pages/AccountsPage';
import { LoginPage } from './pages/auth/LoginPage';
import { RegisterPage } from './pages/auth/RegisterPage';
import { DashboardPage } from './pages/DashboardPage';
import { FixedDepositsPage } from './pages/FixedDepositsPage';
import { HistoryPage } from './pages/HistoryPage';
import { HomeRedirect } from './pages/HomeRedirect';
import { LoanDetailPage } from './pages/LoanDetailPage';
import { LoansPage } from './pages/LoansPage';
import { NotFoundPage } from './pages/NotFoundPage';
import { ProfilePage } from './pages/ProfilePage';
import { TransferPage } from './pages/TransferPage';

// Admin screens are a separate chunk: customers never download them.
const admin = (name: string) => async () => {
  const module: Record<string, React.ComponentType> = await import(`./pages/admin/${name}.tsx`);
  return { Component: module[name] };
};

export const router = createBrowserRouter([
  {
    element: <GuestOnly />,
    children: [
      { path: '/login', element: <LoginPage /> },
      { path: '/register', element: <RegisterPage /> },
    ],
  },
  {
    element: <RequireAuth />,
    children: [
      {
        element: <AppLayout />,
        children: [
          { path: '/', element: <HomeRedirect><DashboardPage /></HomeRedirect> },
          { path: '/accounts', element: <AccountsPage /> },
          { path: '/transfer', element: <TransferPage /> },
          { path: '/history', element: <HistoryPage /> },
          { path: '/fixed-deposits', element: <FixedDepositsPage /> },
          { path: '/loans', element: <LoansPage /> },
          { path: '/loans/:loanId', element: <LoanDetailPage /> },
          { path: '/profile', element: <ProfilePage /> },
          {
            path: '/admin',
            element: <RequireAdmin />,
            children: [
              { index: true, lazy: admin('AdminOverviewPage') },
              { path: 'users', lazy: admin('AdminUsersPage') },
              { path: 'accounts', lazy: admin('AdminAccountsPage') },
              { path: 'transfers', lazy: admin('AdminTransfersPage') },
              { path: 'loans', lazy: admin('AdminLoansPage') },
              { path: 'rates', lazy: admin('AdminRatesPage') },
              { path: 'jobs', lazy: admin('AdminJobsPage') },
              { path: 'audit', lazy: admin('AdminAuditPage') },
            ],
          },
          { path: '*', element: <NotFoundPage /> },
        ],
      },
    ],
  },
]);
