import { useQuery } from '@tanstack/react-query';
import { accountsApi, creditApi } from '../api/endpoints';

/** Query keys in one place, so mutations invalidate exactly what they change. */
export const queryKeys = {
  accounts: ['accounts'] as const,
  history: ['history'] as const,
  creditScore: ['credit-score'] as const,
  fds: ['fds'] as const,
  fdRates: ['fd-rates'] as const,
  loans: ['loans'] as const,
  loanProducts: ['loan-products'] as const,
  activity: ['activity'] as const,
  admin: ['admin'] as const,
};

export function useAccounts() {
  return useQuery({ queryKey: queryKeys.accounts, queryFn: accountsApi.list });
}

export function useCreditScore() {
  return useQuery({ queryKey: queryKeys.creditScore, queryFn: creditApi.score });
}

/** Accounts that can send money / fund products. */
export function useActiveAccounts() {
  const query = useAccounts();
  return { ...query, active: (query.data ?? []).filter((a) => a.status === 'ACTIVE') };
}
