import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { adminApi } from '../../api/endpoints';
import type { AdminUser, Role } from '../../api/types';
import { QueryState } from '../../components/QueryState';
import { RemarksDialog } from '../../components/RemarksDialog';
import { SearchBox } from '../../components/SearchBox';
import { StatusBadge } from '../../components/StatusBadge';
import {
  Badge, Button, Card, DetailList, EmptyState, Modal, PageHeader, Pagination, SelectField, TableWrap, tableClasses as t,
} from '../../components/ui';
import { queryKeys } from '../../hooks/queries';
import { useDecision } from '../../hooks/useDecision';
import { formatDate, formatINR, humanize } from '../../lib/format';

function UserDetail({ userId }: { userId: number }) {
  const detail = useQuery({ queryKey: [...queryKeys.admin, 'user', userId], queryFn: () => adminApi.user(userId) });
  return (
    <QueryState query={detail}>
      {(d) => (
        <div className="space-y-4">
          <DetailList items={[
            ['Email', d.user.email], ['Phone', d.user.phone], ['PAN', d.user.maskedPan],
            ['Monthly income', formatINR(d.user.monthlyIncome)], ['Member since', formatDate(d.user.memberSince)],
            ['Active FDs', d.activeFixedDeposits], ['Running loans', d.runningLoans],
          ]} />
          <div>
            <p className="mb-2 text-sm font-semibold">Accounts</p>
            {d.accounts.length === 0 ? <p className="text-sm text-slate-500">None</p> : (
              <ul className="divide-y divide-slate-100 text-sm">
                {d.accounts.map((a) => (
                  <li key={a.id} className="flex items-center justify-between py-2">
                    <span className="font-mono text-xs">{a.accountNumber} <span className="font-sans text-slate-500">{humanize(a.type)}</span></span>
                    <span className="flex items-center gap-2">{formatINR(a.balance)} <StatusBadge status={a.status} /></span>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>
      )}
    </QueryState>
  );
}

export function AdminUsersPage() {
  const [q, setQ] = useState('');
  const [role, setRole] = useState<Role | ''>('');
  const [enabled, setEnabled] = useState('');
  const [page, setPage] = useState(0);
  const [viewing, setViewing] = useState<AdminUser | null>(null);

  const users = useQuery({
    queryKey: [...queryKeys.admin, 'users', q, role, enabled, page],
    queryFn: () => adminApi.users(q || undefined, role || undefined, enabled === '' ? undefined : enabled === 'true', { page, size: 20 }),
    placeholderData: keepPreviousData,
  });
  const decision = useDecision<AdminUser, 'disable' | 'enable'>((u, action, remarks) =>
    action === 'disable' ? adminApi.disableUser(u.id, remarks) : adminApi.enableUser(u.id, remarks));

  return (
    <>
      <PageHeader title="Customers" subtitle="Disabling a customer signs them out everywhere and blocks sign-in" />
      <Card>
        <div className="mb-5 grid gap-3 sm:grid-cols-3">
          <SearchBox label="Search" placeholder="Name, email, phone or PAN" value={q} onChange={(v) => { setQ(v); setPage(0); }} />
          <SelectField label="Role" value={role} placeholder="Any" onChange={(e) => { setRole(e.target.value as Role | ''); setPage(0); }}
                       options={[{ value: 'CUSTOMER', label: 'Customer' }, { value: 'ADMIN', label: 'Admin' }]} />
          <SelectField label="Status" value={enabled} placeholder="Any" onChange={(e) => { setEnabled(e.target.value); setPage(0); }}
                       options={[{ value: 'true', label: 'Enabled' }, { value: 'false', label: 'Disabled' }]} />
        </div>
        <QueryState query={users}>
          {(data) => data.content.length === 0 ? <EmptyState title="No customers match" /> : (
            <>
              <TableWrap>
                <table className={t.table}>
                  <thead><tr>
                    <th className={t.th}>Name</th><th className={t.th}>Contact</th><th className={t.th}>PAN</th>
                    <th className={t.th}>Joined</th><th className={t.th}>Status</th><th className={t.th} />
                  </tr></thead>
                  <tbody className="divide-y divide-slate-100">
                    {data.content.map((u) => (
                      <tr key={u.id} className={t.row}>
                        <td className={t.td}>
                          <button type="button" className="font-medium text-indigo-600 hover:underline" onClick={() => setViewing(u)}>{u.fullName}</button>
                          <span className="ml-2 space-x-1">
                            {u.role === 'ADMIN' && <Badge tone="indigo">Admin</Badge>}
                            {u.seniorCitizen && <Badge tone="green">Senior</Badge>}
                          </span>
                        </td>
                        <td className={t.td}><p>{u.email}</p><p className="text-xs text-slate-500">{u.phone}</p></td>
                        <td className={`${t.td} font-mono text-xs`}>{u.maskedPan}</td>
                        <td className={t.td}>{formatDate(u.memberSince)}</td>
                        <td className={t.td}><Badge tone={u.enabled ? 'green' : 'red'}>{u.enabled ? 'Enabled' : 'Disabled'}</Badge></td>
                        <td className={t.td}>
                          {u.role === 'CUSTOMER' && (u.enabled
                            ? <Button size="sm" variant="danger" onClick={() => decision.open(u, 'disable')}>Disable</Button>
                            : <Button size="sm" variant="success" onClick={() => decision.open(u, 'enable')}>Enable</Button>)}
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
      <Modal open={viewing !== null} title={viewing?.fullName ?? ''} onClose={() => setViewing(null)}>
        {viewing && <UserDetail userId={viewing.id} />}
      </Modal>
      <RemarksDialog open={decision.pending !== null}
                     title={`${decision.pending?.action === 'disable' ? 'Disable' : 'Enable'} ${decision.pending?.target.fullName ?? ''}`}
                     confirmLabel={decision.pending?.action === 'disable' ? 'Disable customer' : 'Enable customer'}
                     tone={decision.pending?.action === 'disable' ? 'danger' : 'success'}
                     pending={decision.mutation.isPending} error={decision.mutation.error}
                     onConfirm={decision.confirm} onClose={decision.close} />
    </>
  );
}
