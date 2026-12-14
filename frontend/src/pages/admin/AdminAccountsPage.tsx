import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { adminApi } from '../../api/endpoints';
import type { AccountStatus, AccountType, AdminAccount } from '../../api/types';
import { QueryState } from '../../components/QueryState';
import { RemarksDialog } from '../../components/RemarksDialog';
import { SearchBox } from '../../components/SearchBox';
import { StatusBadge } from '../../components/StatusBadge';
import { Button, Card, EmptyState, PageHeader, Pagination, SelectField, TableWrap, tableClasses as t } from '../../components/ui';
import { queryKeys } from '../../hooks/queries';
import { useDecision } from '../../hooks/useDecision';
import { formatDate, formatINR, humanize } from '../../lib/format';

export function AdminAccountsPage() {
  const [q, setQ] = useState('');
  const [status, setStatus] = useState<AccountStatus | ''>('');
  const [type, setType] = useState<AccountType | ''>('');
  const [page, setPage] = useState(0);

  const accounts = useQuery({
    queryKey: [...queryKeys.admin, 'accounts', q, status, type, page],
    queryFn: () => adminApi.accounts(q || undefined, status || undefined, type || undefined, { page, size: 20 }),
    placeholderData: keepPreviousData,
  });
  const decision = useDecision<AdminAccount, 'freeze' | 'unfreeze'>((a, action, remarks) =>
    action === 'freeze' ? adminApi.freeze(a.id, remarks) : adminApi.unfreeze(a.id, remarks));

  return (
    <>
      <PageHeader title="Accounts" subtitle="A frozen account can neither send nor receive money" />
      <Card>
        <div className="mb-5 grid gap-3 sm:grid-cols-3">
          <SearchBox label="Search" placeholder="Account number or owner" value={q} onChange={(v) => { setQ(v); setPage(0); }} />
          <SelectField label="Status" value={status} placeholder="Any" onChange={(e) => { setStatus(e.target.value as AccountStatus | ''); setPage(0); }}
                       options={(['ACTIVE', 'FROZEN', 'CLOSED'] as const).map((v) => ({ value: v, label: humanize(v) }))} />
          <SelectField label="Type" value={type} placeholder="Customer accounts" onChange={(e) => { setType(e.target.value as AccountType | ''); setPage(0); }}
                       options={(['SAVINGS', 'CURRENT', 'INTERNAL'] as const).map((v) => ({ value: v, label: humanize(v) }))} />
        </div>
        <QueryState query={accounts}>
          {(data) => data.content.length === 0 ? <EmptyState title="No accounts match" /> : (
            <>
              <TableWrap>
                <table className={t.table}>
                  <thead><tr>
                    <th className={t.th}>Account</th><th className={t.th}>Owner</th><th className={t.thRight}>Balance</th>
                    <th className={t.th}>Opened</th><th className={t.th}>Status</th><th className={t.th} />
                  </tr></thead>
                  <tbody className="divide-y divide-slate-100">
                    {data.content.map((a) => (
                      <tr key={a.id} className={t.row}>
                        <td className={t.td}><p className="font-mono text-xs font-semibold">{a.accountNumber}</p><p className="text-xs text-slate-500">{humanize(a.type)}</p></td>
                        <td className={t.td}>{a.ownerName ? <><p>{a.ownerName}</p><p className="text-xs text-slate-500">{a.ownerEmail}</p></> : <span className="text-slate-400">Bank</span>}</td>
                        <td className={t.tdRight}>{formatINR(a.balance)}</td>
                        <td className={t.td}>{formatDate(a.openedAt)}</td>
                        <td className={t.td}><StatusBadge status={a.status} /></td>
                        <td className={t.td}>
                          {a.type !== 'INTERNAL' && a.status === 'ACTIVE' && <Button size="sm" variant="danger" onClick={() => decision.open(a, 'freeze')}>Freeze</Button>}
                          {a.status === 'FROZEN' && <Button size="sm" variant="success" onClick={() => decision.open(a, 'unfreeze')}>Unfreeze</Button>}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </TableWrap>
              <Pagination page={data} onChange={setPage} />
            </>
          )}
        </QueryState>
      </Card>
      <RemarksDialog open={decision.pending !== null}
                     title={`${decision.pending?.action === 'freeze' ? 'Freeze' : 'Unfreeze'} ${decision.pending?.target.accountNumber ?? ''}`}
                     confirmLabel={decision.pending?.action === 'freeze' ? 'Freeze account' : 'Unfreeze account'}
                     tone={decision.pending?.action === 'freeze' ? 'danger' : 'success'}
                     pending={decision.mutation.isPending} error={decision.mutation.error}
                     onConfirm={decision.confirm} onClose={decision.close} />
    </>
  );
}
