import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useSearchParams } from 'react-router';
import { transactionsApi } from '../api/endpoints';
import type { HistoryFilters, TransactionType } from '../api/types';
import { QueryState } from '../components/QueryState';
import { StatusBadge } from '../components/StatusBadge';
import { Button, Card, EmptyState, PageHeader, Pagination, SelectField, TableWrap, TextField, tableClasses as t } from '../components/ui';
import { queryKeys, useAccounts } from '../hooks/queries';
import { formatDateTime, formatINR, humanize } from '../lib/format';

const TYPES: TransactionType[] = ['DEPOSIT', 'WITHDRAWAL', 'TRANSFER', 'FD_OPEN', 'FD_MATURITY_PAYOUT',
  'FD_PREMATURE_CLOSURE', 'LOAN_DISBURSAL', 'LOAN_EMI'];

/** Filters live in the URL: a filtered statement can be bookmarked, shared, and survives a reload. */
export function HistoryPage() {
  const [params, setParams] = useSearchParams();
  const accounts = useAccounts();
  const filters: HistoryFilters = {
    accountId: params.get('accountId') ? Number(params.get('accountId')) : undefined,
    type: (params.get('type') as TransactionType | null) ?? undefined,
    from: params.get('from') ?? undefined,
    to: params.get('to') ?? undefined,
  };
  const page = Number(params.get('page') ?? 0);

  const history = useQuery({
    queryKey: [...queryKeys.history, filters, page],
    queryFn: () => transactionsApi.history(filters, { page, size: 20, sort: 'createdAt,desc' }),
    placeholderData: keepPreviousData, // keep the table on screen while the next page loads
  });

  function update(name: string, value: string) {
    const next = new URLSearchParams(params);
    if (value) next.set(name, value); else next.delete(name);
    if (name !== 'page') next.delete('page');
    setParams(next, { replace: true });
  }

  return (
    <>
      <PageHeader title="Transaction history" subtitle="Your statement: every ledger entry with the balance after it" />
      <Card>
        <div className="mb-5 grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
          <SelectField label="Account" value={params.get('accountId') ?? ''} onChange={(e) => update('accountId', e.target.value)}
                       placeholder="All accounts" options={(accounts.data ?? []).map((a) => ({ value: a.id, label: a.accountNumber }))} />
          <SelectField label="Type" value={params.get('type') ?? ''} onChange={(e) => update('type', e.target.value)}
                       placeholder="All types" options={TYPES.map((v) => ({ value: v, label: humanize(v) }))} />
          <TextField label="From" type="date" value={params.get('from') ?? ''} onChange={(e) => update('from', e.target.value)} />
          <TextField label="To" type="date" value={params.get('to') ?? ''} onChange={(e) => update('to', e.target.value)} />
          <div className="flex items-end"><Button variant="ghost" onClick={() => setParams({}, { replace: true })}>Clear filters</Button></div>
        </div>
        <QueryState query={history}>
          {(data) => data.content.length === 0 ? <EmptyState title="No transactions match these filters" /> : (
            <>
              <TableWrap>
                <table className={t.table}>
                  <thead>
                    <tr>
                      <th className={t.th}>Date</th><th className={t.th}>Description</th><th className={t.th}>Account</th>
                      <th className={t.th}>Status</th><th className={t.thRight}>Amount</th><th className={t.thRight}>Balance</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {data.content.map((e) => (
                      <tr key={e.entryId} className={t.row}>
                        <td className={t.td}>{formatDateTime(e.createdAt)}</td>
                        <td className={t.td}>
                          <p className="font-medium text-slate-900">{e.description ?? humanize(e.type)}</p>
                          <p className="text-xs text-slate-500">
                            {humanize(e.type)}{e.counterpartyAccountNumber && ` · ${e.direction === 'CREDIT' ? 'from' : 'to'} ${e.counterpartyAccountNumber}`}
                          </p>
                        </td>
                        <td className={`${t.td} font-mono text-xs`}>{e.accountNumber}</td>
                        <td className={t.td}><StatusBadge status={e.status} /></td>
                        <td className={`${t.tdRight} font-semibold ${e.direction === 'CREDIT' ? 'text-emerald-600' : ''}`}>
                          {e.direction === 'CREDIT' ? '+' : '−'}{formatINR(e.amount)}
                        </td>
                        <td className={t.tdRight}>{formatINR(e.balanceAfter)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </TableWrap>
              <Pagination page={data} onChange={(p) => update('page', String(p))} />
            </>
          )}
        </QueryState>
      </Card>
    </>
  );
}
