import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { adminApi } from '../../api/endpoints';
import { DonutChart, SimpleBarChart } from '../../components/charts';
import { QueryState } from '../../components/QueryState';
import { Card, PageHeader, StatCard } from '../../components/ui';
import { queryKeys } from '../../hooks/queries';
import { formatDate, formatDateTime, formatINR, humanize } from '../../lib/format';

export function AdminOverviewPage() {
  const stats = useQuery({ queryKey: [...queryKeys.admin, 'stats'], queryFn: adminApi.stats, refetchInterval: 30_000 });
  return (
    <>
      <PageHeader title="Bank overview"
                  subtitle={stats.data && `Business date ${formatDate(stats.data.businessDate)} · updated ${formatDateTime(stats.data.generatedAt)}`} />
      <QueryState query={stats}>
        {(s) => (
          <div className="space-y-6">
            <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
              <StatCard label="Customers" value={s.customers.total} tone="indigo"
                        hint={`${s.customers.registeredToday} new today · ${s.customers.disabled} disabled`} />
              <StatCard label="Customer deposits" value={formatINR(s.accounts.totalCustomerBalance)} tone="emerald"
                        hint={`${s.accounts.active} active accounts · ${s.accounts.frozen} frozen`} />
              <StatCard label="Loan book" value={formatINR(s.loans.outstandingPrincipal)}
                        hint={`Interest ${formatINR(s.loans.interestEarned)} · fees ${formatINR(s.loans.feesEarned)}`} />
              <StatCard label="Fixed deposits" value={formatINR(s.fixedDeposits.principal)}
                        hint={`${s.fixedDeposits.active} active · interest paid ${formatINR(s.fixedDeposits.interestPaidToDate)}`} />
            </div>
            <div className="grid gap-4 sm:grid-cols-2">
              <Link to="/admin/transfers" className="block">
                <StatCard label="Transfers awaiting review" value={s.pendingReviews.transfers}
                          tone={s.pendingReviews.transfers > 0 ? 'amber' : 'slate'} hint={`${formatINR(s.pendingReviews.transferAmount)} held`} />
              </Link>
              <Link to="/admin/loans" className="block">
                <StatCard label="Loans awaiting review" value={s.pendingReviews.loans} tone={s.pendingReviews.loans > 0 ? 'amber' : 'slate'} hint="Open review queue →" />
              </Link>
            </div>
            <div className="grid gap-6 lg:grid-cols-2">
              <Card title="Today's transactions">
                <SimpleBarChart currency={false} data={[
                  { name: 'Deposits', value: s.today.deposits }, { name: 'Withdrawals', value: s.today.withdrawals },
                  { name: 'Transfers', value: s.today.transfers },
                ]} />
              </Card>
              <Card title="Loans by status">
                <DonutChart currency={false} slices={Object.entries(s.loans.countByStatus).map(([k, v]) => ({ name: humanize(k), value: v ?? 0 }))} />
              </Card>
            </div>
          </div>
        )}
      </QueryState>
    </>
  );
}
