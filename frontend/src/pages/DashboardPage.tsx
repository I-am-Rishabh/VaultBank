import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { fdApi, loanApi, transactionsApi } from '../api/endpoints';
import { useAuth } from '../auth/AuthContext';
import { BalanceTrendChart, DonutChart } from '../components/charts';
import { QueryState } from '../components/QueryState';
import { StatusBadge } from '../components/StatusBadge';
import { TransactionList } from '../components/TransactionList';
import { Card, EmptyState, PageHeader, StatCard } from '../components/ui';
import { queryKeys, useAccounts, useCreditScore } from '../hooks/queries';
import { formatINR, humanize } from '../lib/format';

function greeting(): string {
  const hour = new Date().getHours();
  return hour < 12 ? 'Good morning' : hour < 17 ? 'Good afternoon' : 'Good evening';
}

function CreditScoreGauge({ score }: { score: number }) {
  const pct = ((score - 300) / 600) * 100;
  return (
    <div>
      <div className="relative h-2 rounded-full bg-gradient-to-r from-rose-500 via-amber-400 to-emerald-500">
        <span className="absolute -top-1 h-4 w-1 rounded bg-slate-900" style={{ left: `calc(${pct}% - 2px)` }} />
      </div>
      <div className="mt-1 flex justify-between text-[10px] text-slate-400"><span>300</span><span>650</span><span>750</span><span>900</span></div>
    </div>
  );
}

export function DashboardPage() {
  const { user } = useAuth();
  const accounts = useAccounts();
  const credit = useCreditScore();
  const activeFds = useQuery({ queryKey: [...queryKeys.fds, 'ACTIVE'], queryFn: () => fdApi.list('ACTIVE', { size: 100 }) });
  const loans = useQuery({ queryKey: [...queryKeys.loans, 'all'], queryFn: () => loanApi.list(undefined, { size: 100 }) });
  const primary = accounts.data?.find((a) => a.type === 'SAVINGS') ?? accounts.data?.[0];
  const statement = useQuery({
    queryKey: [...queryKeys.history, 'dashboard', primary?.id],
    queryFn: () => transactionsApi.history({ accountId: primary!.id }, { size: 60, sort: 'createdAt,desc' }),
    enabled: primary !== undefined,
  });
  const recent = useQuery({
    queryKey: [...queryKeys.history, 'recent'],
    queryFn: () => transactionsApi.history({}, { size: 6, sort: 'createdAt,desc' }),
  });

  const cash = (accounts.data ?? []).reduce((sum, a) => sum + a.balance, 0);
  const fdTotal = (activeFds.data?.content ?? []).reduce((sum, f) => sum + f.principal, 0);
  const runningLoans = (loans.data?.content ?? []).filter((l) => l.status === 'DISBURSED' || l.status === 'OVERDUE');
  const owed = runningLoans.reduce((sum, l) => sum + l.outstandingPrincipal, 0);
  const overdue = runningLoans.some((l) => l.status === 'OVERDUE');
  const trend = [...(statement.data?.content ?? [])].reverse().map((e) => ({ at: e.createdAt, balance: e.balanceAfter }));

  return (
    <>
      <PageHeader title={`${greeting()}, ${user?.fullName.split(' ')[0] ?? ''}`}
                  subtitle={user?.seniorCitizen ? 'Senior citizen: +0.50% on fixed deposits' : 'Here is your money at a glance'} />

      {overdue && (
        <div className="mb-6 rounded-xl bg-rose-50 p-4 text-sm text-rose-800 ring-1 ring-rose-200">
          An EMI is overdue. Add funds to your loan account. It is retried daily, with a one-time late fee. <Link to="/loans" className="font-semibold underline">View loans</Link>
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard label="Total balance" value={formatINR(cash)} hint={`${accounts.data?.length ?? 0} account(s)`} tone="indigo" />
        <StatCard label="Fixed deposits" value={formatINR(fdTotal)} hint={`${activeFds.data?.totalElements ?? 0} active`} tone="emerald" />
        <StatCard label="Loan outstanding" value={formatINR(owed)} hint={`${runningLoans.length} running`} tone={overdue ? 'rose' : 'amber'} />
        <div className="rounded-xl bg-white p-5 shadow-sm ring-1 ring-slate-200">
          <p className="text-xs font-medium uppercase tracking-wide text-slate-500">Credit score</p>
          {credit.data ? (
            <>
              <p className="mt-2 flex items-center gap-2 text-2xl font-bold text-slate-900">
                {credit.data.score} <StatusBadge status={credit.data.band} />
              </p>
              <div className="mt-3"><CreditScoreGauge score={credit.data.score} /></div>
            </>
          ) : <p className="mt-2 text-sm text-slate-400">…</p>}
        </div>
      </div>

      <div className="mt-6 grid gap-6 lg:grid-cols-3">
        <Card title={primary ? `Balance trend · ${primary.accountNumber}` : 'Balance trend'} className="lg:col-span-2">
          {trend.length > 1 ? <BalanceTrendChart points={trend} /> : (
            <EmptyState title="Not enough activity yet">Make a deposit to see your balance over time.</EmptyState>
          )}
        </Card>
        <Card title="Where your money is">
          {cash + fdTotal > 0 ? (
            <DonutChart slices={[
              ...(accounts.data ?? []).map((a) => ({ name: `${humanize(a.type)} ··${a.accountNumber.slice(-4)}`, value: a.balance })),
              { name: 'Fixed deposits', value: fdTotal },
            ]} />
          ) : <EmptyState title="Nothing here yet" />}
        </Card>
      </div>

      <div className="mt-6 grid gap-6 lg:grid-cols-3">
        <Card title="Accounts" actions={<Link to="/accounts" className="text-sm font-medium text-indigo-600 hover:underline">Manage</Link>}>
          <QueryState query={accounts}>
            {(list) => list.length === 0 ? (
              <EmptyState title="No accounts yet"><Link to="/accounts" className="text-indigo-600 hover:underline">Open one</Link></EmptyState>
            ) : (
              <ul className="space-y-3">
                {list.map((a) => (
                  <li key={a.id} className="flex items-center justify-between">
                    <div>
                      <p className="text-sm font-medium">{humanize(a.type)}</p>
                      <p className="font-mono text-xs text-slate-500">{a.accountNumber}</p>
                    </div>
                    <div className="text-right">
                      <p className="text-sm font-semibold tabular-nums">{formatINR(a.balance)}</p>
                      {a.status !== 'ACTIVE' && <StatusBadge status={a.status} />}
                    </div>
                  </li>
                ))}
              </ul>
            )}
          </QueryState>
        </Card>
        <Card title="Recent activity" className="lg:col-span-2"
              actions={<Link to="/history" className="text-sm font-medium text-indigo-600 hover:underline">See all</Link>}>
          <QueryState query={recent}>
            {(page) => page.content.length ? <TransactionList entries={page.content} /> : <EmptyState title="No transactions yet" />}
          </QueryState>
        </Card>
      </div>
    </>
  );
}
