import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { adminApi } from '../../api/endpoints';
import { AuditTable } from '../../components/AuditTable';
import { QueryState } from '../../components/QueryState';
import { SearchBox } from '../../components/SearchBox';
import { Button, Card, EmptyState, PageHeader, Pagination, SelectField, TextField } from '../../components/ui';
import { queryKeys } from '../../hooks/queries';
import { humanize } from '../../lib/format';

const ACTIONS = ['REGISTER', 'LOGIN', 'LOGIN_FAILED', 'LOGOUT', 'REFRESH_TOKEN_REUSE', 'USER_DISABLED', 'USER_ENABLED',
  'ACCOUNT_OPENED', 'ACCOUNT_FROZEN', 'ACCOUNT_UNFROZEN', 'DEPOSIT', 'WITHDRAWAL', 'TRANSFER', 'TRANSFER_HELD',
  'TRANSFER_APPROVED', 'TRANSFER_REJECTED', 'FD_OPENED', 'FD_PREMATURE_CLOSURE', 'FD_MATURED', 'FD_RENEWED',
  'FD_RATE_CHANGED', 'LOAN_APPLIED', 'LOAN_APPROVED', 'LOAN_REJECTED', 'LOAN_DISBURSED', 'EMI_PAID', 'EMI_MISSED',
  'LOAN_CLOSED', 'LOAN_RATE_CHANGED', 'JOB_RUN'];
const ENTITY_TYPES = ['USER', 'ACCOUNT', 'TRANSACTION', 'FIXED_DEPOSIT', 'FD_RATE_SLAB', 'LOAN', 'LOAN_PRODUCT', 'JOB'];

interface Filters { actorId?: number; action?: string; entityType?: string; entityId?: string; from?: string; to?: string }

export function AdminAuditPage() {
  const [filters, setFilters] = useState<Filters>({});
  const [page, setPage] = useState(0);
  const set = (patch: Partial<Filters>) => { setFilters((f) => ({ ...f, ...patch })); setPage(0); };
  const logs = useQuery({
    queryKey: [...queryKeys.admin, 'audit', filters, page],
    queryFn: () => adminApi.audit(filters, { page, size: 50 }),
    placeholderData: keepPreviousData,
  });

  return (
    <>
      <PageHeader title="Audit log" subtitle="Append-only: the database rejects UPDATE, DELETE and TRUNCATE on this table" />
      <Card>
        <div className="mb-5 grid gap-3 sm:grid-cols-3 xl:grid-cols-6">
          <SelectField label="Action" value={filters.action ?? ''} placeholder="Any" onChange={(e) => set({ action: e.target.value || undefined })}
                       options={ACTIONS.map((a) => ({ value: a, label: humanize(a) }))} />
          <SelectField label="Entity" value={filters.entityType ?? ''} placeholder="Any" onChange={(e) => set({ entityType: e.target.value || undefined })}
                       options={ENTITY_TYPES.map((a) => ({ value: a, label: humanize(a) }))} />
          <SearchBox label="Entity id" placeholder="e.g. LN00000001" value={filters.entityId ?? ''} onChange={(v) => set({ entityId: v || undefined })} />
          <SearchBox label="Actor id" placeholder="User id" value={filters.actorId?.toString() ?? ''}
                     onChange={(v) => set({ actorId: /^\d+$/.test(v) ? Number(v) : undefined })} />
          <TextField label="From" type="date" value={filters.from ?? ''} onChange={(e) => set({ from: e.target.value || undefined })} />
          <TextField label="To" type="date" value={filters.to ?? ''} onChange={(e) => set({ to: e.target.value || undefined })} />
        </div>
        <div className="mb-4"><Button size="sm" variant="ghost" onClick={() => { setFilters({}); setPage(0); }}>Clear filters</Button></div>
        <QueryState query={logs}>
          {(data) => data.content.length === 0 ? <EmptyState title="No events match" /> : (
            <><AuditTable entries={data.content} showActor /><Pagination page={data} onChange={setPage} /></>
          )}
        </QueryState>
      </Card>
    </>
  );
}
