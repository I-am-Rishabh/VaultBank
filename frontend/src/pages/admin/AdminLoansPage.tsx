import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { adminApi } from '../../api/endpoints';
import type { Loan, LoanStatus } from '../../api/types';
import { QueryState } from '../../components/QueryState';
import { RemarksDialog } from '../../components/RemarksDialog';
import { StatusBadge } from '../../components/StatusBadge';
import { Button, Card, EmptyState, PageHeader, Pagination, SelectField, TableWrap, tableClasses as t } from '../../components/ui';
import { queryKeys } from '../../hooks/queries';
import { useDecision } from '../../hooks/useDecision';
import { formatDateTime, formatINR, formatPercent, formatRatio, humanize, tenureLabel } from '../../lib/format';

const STATUSES: LoanStatus[] = ['UNDER_REVIEW', 'APPROVED', 'DISBURSED', 'OVERDUE', 'CLOSED', 'REJECTED'];

export function AdminLoansPage() {
  const [status, setStatus] = useState<LoanStatus>('UNDER_REVIEW');
  const [page, setPage] = useState(0);
  const loans = useQuery({
    queryKey: [...queryKeys.admin, 'loans', status, page],
    queryFn: () => adminApi.loans(status, { page, size: 20 }),
    placeholderData: keepPreviousData,
  });
  const decision = useDecision<Loan, 'approve' | 'reject'>((loan, action, remarks) =>
    action === 'approve' ? adminApi.approveLoan(loan.id, remarks) : adminApi.rejectLoan(loan.id, remarks));

  return (
    <>
      <PageHeader title="Loans" subtitle="GOOD and FAIR credit bands need an officer's decision; the queue is oldest first" />
      <Card actions={
        <div className="w-48">
          <SelectField label="Status" value={status} onChange={(e) => { setStatus(e.target.value as LoanStatus); setPage(0); }}
                       options={STATUSES.map((s) => ({ value: s, label: humanize(s) }))} />
        </div>
      }>
        <QueryState query={loans}>
          {(data) => data.content.length === 0 ? <EmptyState title={`No ${humanize(status).toLowerCase()} loans`} /> : (
            <>
              <TableWrap>
                <table className={t.table}>
                  <thead><tr>
                    <th className={t.th}>Loan</th><th className={t.thRight}>Amount</th><th className={t.th}>Credit</th>
                    <th className={t.thRight}>Rate / EMI</th><th className={t.thRight}>FOIR</th><th className={t.th}>Reason</th>
                    <th className={t.th}>Status</th><th className={t.th} />
                  </tr></thead>
                  <tbody className="divide-y divide-slate-100">
                    {data.content.map((l) => (
                      <tr key={l.id} className={t.row}>
                        <td className={t.td}>
                          <p className="font-mono text-xs font-semibold">{l.loanNumber}</p>
                          <p className="text-xs text-slate-500">{humanize(l.loanType)} · {tenureLabel(l.tenureMonths)} · {formatDateTime(l.appliedAt)}</p>
                        </td>
                        <td className={t.tdRight}>{formatINR(l.principal)}</td>
                        <td className={t.td}>{l.creditScore} <StatusBadge status={l.riskBand} /></td>
                        <td className={t.tdRight}><p>{formatPercent(l.annualRate)}</p><p className="text-xs text-slate-500">{formatINR(l.emi)}</p></td>
                        <td className={t.tdRight}>{formatRatio(l.foir)}</td>
                        <td className={`${t.td} max-w-xs text-xs text-slate-600`}>{l.reviewRemarks ?? l.decisionReason}</td>
                        <td className={t.td}><StatusBadge status={l.status} /></td>
                        <td className={`${t.td} space-x-2 whitespace-nowrap`}>
                          {l.status === 'UNDER_REVIEW' && <>
                            <Button size="sm" variant="success" onClick={() => decision.open(l, 'approve')}>Approve</Button>
                            <Button size="sm" variant="danger" onClick={() => decision.open(l, 'reject')}>Reject</Button>
                          </>}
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
                     title={decision.pending ? `${decision.pending.action === 'approve' ? 'Approve' : 'Reject'} ${decision.pending.target.loanNumber}` : ''}
                     confirmLabel={decision.pending?.action === 'approve' ? 'Approve loan' : 'Reject loan'}
                     tone={decision.pending?.action === 'approve' ? 'success' : 'danger'}
                     pending={decision.mutation.isPending} error={decision.mutation.error}
                     onConfirm={decision.confirm} onClose={decision.close} />
    </>
  );
}
