import { keepPreviousData, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { adminApi } from '../../api/endpoints';
import type { TransactionResult } from '../../api/types';
import { QueryState } from '../../components/QueryState';
import { RemarksDialog } from '../../components/RemarksDialog';
import { Button, Card, EmptyState, PageHeader, Pagination, TableWrap, tableClasses as t } from '../../components/ui';
import { queryKeys } from '../../hooks/queries';
import { useDecision } from '../../hooks/useDecision';
import { formatDateTime, formatINR } from '../../lib/format';

export function AdminTransfersPage() {
  const queryClient = useQueryClient();
  const [page, setPage] = useState(0);
  const pending = useQuery({
    queryKey: [...queryKeys.admin, 'pending-transfers', page],
    queryFn: () => adminApi.pendingTransfers({ page, size: 20 }),
    placeholderData: keepPreviousData,
  });
  const decision = useDecision<TransactionResult, 'approve' | 'reject'>(async (tx, action, remarks) => {
    const result = action === 'approve' ? await adminApi.approveTransfer(tx.reference, remarks) : await adminApi.rejectTransfer(tx.reference, remarks);
    void queryClient.invalidateQueries({ queryKey: queryKeys.accounts }); // the admin may also hold accounts
    return result;
  });

  return (
    <>
      <PageHeader title="Transfer reviews" subtitle="Transfers above ₹1,00,000 to another customer wait here. The money is held in INT-HOLD meanwhile." />
      <Card>
        <QueryState query={pending}>
          {(data) => data.content.length === 0 ? <EmptyState title="Nothing to review">All caught up.</EmptyState> : (
            <>
              <TableWrap>
                <table className={t.table}>
                  <thead><tr>
                    <th className={t.th}>Requested</th><th className={t.th}>Reference</th><th className={t.th}>From → To</th>
                    <th className={t.thRight}>Amount</th><th className={t.th}>Note</th><th className={t.th} />
                  </tr></thead>
                  <tbody className="divide-y divide-slate-100">
                    {data.content.map((tx) => (
                      <tr key={tx.reference} className={t.row}>
                        <td className={t.td}>{formatDateTime(tx.createdAt)}</td>
                        <td className={`${t.td} font-mono text-xs`}>{tx.reference}</td>
                        <td className={`${t.td} font-mono text-xs`}>{tx.sourceAccountNumber} → {tx.destinationAccountNumber}</td>
                        <td className={`${t.tdRight} font-semibold`}>{formatINR(tx.amount)}</td>
                        <td className={`${t.td} text-xs text-slate-600`}>{tx.description}</td>
                        <td className={`${t.td} space-x-2 whitespace-nowrap`}>
                          <Button size="sm" variant="success" onClick={() => decision.open(tx, 'approve')}>Approve</Button>
                          <Button size="sm" variant="danger" onClick={() => decision.open(tx, 'reject')}>Reject</Button>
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
                     title={decision.pending ? `${decision.pending.action === 'approve' ? 'Approve' : 'Reject'} ${formatINR(decision.pending.target.amount)} transfer` : ''}
                     confirmLabel={decision.pending?.action === 'approve' ? 'Approve: release funds' : 'Reject: refund sender'}
                     tone={decision.pending?.action === 'approve' ? 'success' : 'danger'}
                     pending={decision.mutation.isPending} error={decision.mutation.error}
                     onConfirm={decision.confirm} onClose={decision.close} />
    </>
  );
}
