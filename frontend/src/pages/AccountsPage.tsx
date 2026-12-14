import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useLocation } from 'react-router';
import { accountsApi } from '../api/endpoints';
import type { Account } from '../api/types';
import { MoneyForm } from '../components/MoneyForm';
import { ProblemAlert, QueryState } from '../components/QueryState';
import { StatusBadge } from '../components/StatusBadge';
import { Alert, Button, EmptyState, Modal, PageHeader } from '../components/ui';
import { queryKeys, useAccounts } from '../hooks/queries';
import { formatDate, formatINR, humanize } from '../lib/format';

type Action = { mode: 'deposit' | 'withdraw'; account: Account } | null;

function CopyNumber({ value }: { value: string }) {
  const [copied, setCopied] = useState(false);
  return (
    <button type="button" className="text-xs text-indigo-200 hover:text-white"
            onClick={() => navigator.clipboard?.writeText(value).then(() => { setCopied(true); setTimeout(() => setCopied(false), 1500); })}>
      {copied ? 'Copied' : 'Copy'}
    </button>
  );
}

export function AccountsPage() {
  const queryClient = useQueryClient();
  const accounts = useAccounts();
  const location = useLocation();
  const [action, setAction] = useState<Action>(null);
  const welcome = (location.state as { welcome?: boolean } | null)?.welcome;

  const open = useMutation({
    mutationFn: accountsApi.open,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: queryKeys.accounts }),
  });

  return (
    <>
      <PageHeader title="Accounts" subtitle="Up to 5 accounts per customer"
                  actions={<>
                    <Button variant="secondary" loading={open.isPending && open.variables === 'CURRENT'} onClick={() => open.mutate('CURRENT')}>+ Current</Button>
                    <Button loading={open.isPending && open.variables === 'SAVINGS'} onClick={() => open.mutate('SAVINGS')}>+ Savings account</Button>
                  </>} />
      {welcome && accounts.data?.length === 0 && (
        <div className="mb-6"><Alert tone="success" title="Welcome to VaultBank!">Open your first savings account to get started.</Alert></div>
      )}
      <div className="mb-4"><ProblemAlert error={open.error} /></div>

      <QueryState query={accounts}>
        {(list) => list.length === 0 ? <EmptyState title="You have no accounts yet">Open a savings account above.</EmptyState> : (
          <div className="grid gap-5 md:grid-cols-2 xl:grid-cols-3">
            {list.map((a) => (
              <article key={a.id} className="overflow-hidden rounded-2xl bg-white shadow-sm ring-1 ring-slate-200">
                <div className={`p-5 text-white ${a.type === 'SAVINGS' ? 'bg-gradient-to-br from-indigo-600 to-indigo-800' : 'bg-gradient-to-br from-slate-700 to-slate-900'}`}>
                  <div className="flex items-start justify-between">
                    <p className="text-sm font-medium opacity-90">{humanize(a.type)} account</p>
                    {a.status !== 'ACTIVE' ? <StatusBadge status={a.status} /> : <CopyNumber value={a.accountNumber} />}
                  </div>
                  <p className="mt-3 font-mono text-lg tracking-widest">{a.accountNumber.replace(/(\d{4})(\d{4})(\d{3})/, '$1 $2 $3')}</p>
                  <p className="mt-4 text-xs opacity-75">Available balance</p>
                  <p className="text-2xl font-bold tabular-nums">{formatINR(a.balance)}</p>
                </div>
                <div className="flex items-center justify-between gap-2 p-4">
                  <span className="text-xs text-slate-500">Opened {formatDate(a.openedAt)}</span>
                  <div className="flex gap-2">
                    <Button size="sm" variant="secondary" disabled={a.status !== 'ACTIVE'} onClick={() => setAction({ mode: 'withdraw', account: a })}>Withdraw</Button>
                    <Button size="sm" disabled={a.status !== 'ACTIVE'} onClick={() => setAction({ mode: 'deposit', account: a })}>Deposit</Button>
                  </div>
                </div>
                {a.status === 'FROZEN' && (
                  <p className="border-t border-rose-100 bg-rose-50 px-4 py-2 text-xs text-rose-700">
                    This account is frozen by the bank. Contact support.
                  </p>
                )}
              </article>
            ))}
          </div>
        )}
      </QueryState>

      <Modal open={action !== null} title={action?.mode === 'withdraw' ? 'Withdraw cash' : 'Deposit cash'} onClose={() => setAction(null)}>
        {action && <MoneyForm key={`${action.mode}-${action.account.id}`} mode={action.mode} account={action.account} onDone={() => setAction(null)} />}
      </Modal>
    </>
  );
}
