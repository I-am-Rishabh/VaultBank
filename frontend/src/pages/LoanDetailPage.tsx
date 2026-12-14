import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useLocation, useParams } from 'react-router';
import { loanApi } from '../api/endpoints';
import { AmortizationChart } from '../components/charts';
import { ProblemAlert, QueryState } from '../components/QueryState';
import { ScheduleTable } from '../components/ScheduleTable';
import { StatusBadge } from '../components/StatusBadge';
import { Alert, Button, Card, DetailList, PageHeader, StatCard } from '../components/ui';
import { queryKeys } from '../hooks/queries';
import { formatDate, formatDateTime, formatINR, formatPercent, formatRatio, humanize, tenureLabel } from '../lib/format';
import { useIdempotencyKey } from '../lib/idempotency';

export function LoanDetailPage() {
  const { loanId } = useParams();
  const id = Number(loanId);
  const location = useLocation();
  const justApplied = (location.state as { justApplied?: boolean } | null)?.justApplied;
  const queryClient = useQueryClient();
  const [key] = useIdempotencyKey();

  const loan = useQuery({ queryKey: [...queryKeys.loans, 'detail', id], queryFn: () => loanApi.get(id), enabled: Number.isFinite(id) });
  const schedule = useQuery({
    queryKey: [...queryKeys.loans, 'schedule', id],
    queryFn: () => loanApi.schedule(id),
    enabled: loan.data !== undefined && loan.data.status !== 'REJECTED',
  });
  const accept = useMutation({
    mutationFn: () => loanApi.accept(id, key),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.loans });
      void queryClient.invalidateQueries({ queryKey: queryKeys.accounts });
      void queryClient.invalidateQueries({ queryKey: queryKeys.history });
    },
  });

  return (
    <>
      <PageHeader title={loan.data ? `Loan ${loan.data.loanNumber}` : 'Loan'}
                  subtitle={<Link to="/loans" className="text-indigo-600 hover:underline">← All loans</Link>} />
      <QueryState query={loan}>
        {(l) => (
          <div className="space-y-6">
            {l.status === 'APPROVED' && (
              <Alert tone="success" title={justApplied ? 'Approved instantly!' : 'Your loan is approved'}>
                <p>Accept the offer to receive {formatINR(l.principal)} in account {l.disbursementAccountNumber}. Your EMI will be {formatINR(l.emi)}.</p>
                <div className="mt-3"><Button variant="success" loading={accept.isPending} onClick={() => accept.mutate()}>Accept and disburse</Button></div>
                <div className="mt-2"><ProblemAlert error={accept.error} /></div>
              </Alert>
            )}
            {(l.status === 'UNDER_REVIEW' || l.status === 'APPLIED') && (
              <Alert tone="warning" title="Under review">A loan officer is reviewing your application. {l.decisionReason}</Alert>
            )}
            {l.status === 'REJECTED' && <Alert tone="error" title="Application declined">{l.reviewRemarks ?? l.decisionReason}</Alert>}
            {l.status === 'OVERDUE' && <Alert tone="error" title="EMI overdue">Add funds to {l.disbursementAccountNumber}; the next run collects the missed EMI plus the late fee.</Alert>}

            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
              <StatCard label="Status" value={<StatusBadge status={l.status} />} />
              <StatCard label="Principal" value={formatINR(l.principal)} hint={`${humanize(l.loanType)} · ${tenureLabel(l.tenureMonths)}`} />
              <StatCard label="EMI" value={formatINR(l.emi)} hint={formatPercent(l.annualRate) + ' p.a.'} tone="indigo" />
              <StatCard label="Outstanding" value={formatINR(l.outstandingPrincipal)} tone={l.status === 'OVERDUE' ? 'rose' : 'emerald'} />
            </div>

            <div className="grid gap-6 xl:grid-cols-3">
              <Card title="Details">
                <DetailList items={[
                  ['Credit score at application', <span>{l.creditScore} <StatusBadge status={l.riskBand} /></span>],
                  ['FOIR', formatRatio(l.foir)],
                  ['Account', l.disbursementAccountNumber],
                  ['Applied', formatDateTime(l.appliedAt)],
                  ['Decided', formatDateTime(l.decidedAt)],
                  ['Disbursed', formatDate(l.disbursedOn)],
                  ['Closed', formatDate(l.closedOn)],
                  ['Decision', l.reviewRemarks ?? l.decisionReason ?? '—'],
                ]} />
              </Card>
              {l.status !== 'REJECTED' && (
                <Card title={schedule.data?.projected ? 'Projected schedule' : 'Repayment schedule'} className="xl:col-span-2">
                  <QueryState query={schedule}>
                    {(s) => (
                      <div className="space-y-4">
                        <p className="text-sm text-slate-600">
                          Total interest {formatINR(s.totalInterest)} · total payable {formatINR(s.totalPayable)}
                          {s.projected && ' · dates are fixed when the loan is disbursed'}
                        </p>
                        <AmortizationChart schedule={s.installments} />
                        <ScheduleTable installments={s.installments} />
                      </div>
                    )}
                  </QueryState>
                </Card>
              )}
            </div>
          </div>
        )}
      </QueryState>
    </>
  );
}
