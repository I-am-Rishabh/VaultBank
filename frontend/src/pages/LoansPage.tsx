import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { loanApi } from '../api/endpoints';
import type { LoanProduct, LoanType } from '../api/types';
import { AmortizationChart } from '../components/charts';
import { ProblemAlert, QueryState } from '../components/QueryState';
import { ScheduleTable } from '../components/ScheduleTable';
import { StatusBadge } from '../components/StatusBadge';
import {
  Alert, Button, Card, DetailList, EmptyState, LoadingBlock, PageHeader, Pagination, SelectField, TableWrap, TextField,
  tableClasses as t,
} from '../components/ui';
import { queryKeys, useActiveAccounts, useCreditScore } from '../hooks/queries';
import { useDebouncedValue } from '../hooks/useDebouncedValue';
import { formatDate, formatINR, formatPercent, formatRatio, humanize, tenureLabel } from '../lib/format';
import { useIdempotencyKey } from '../lib/idempotency';
import { parseAmount } from '../lib/money';

const OUTCOME_TONE = { AUTO_APPROVE: 'success', MANUAL_REVIEW: 'warning', REJECT: 'error' } as const;
const OUTCOME_TEXT = {
  AUTO_APPROVE: 'You are pre-approved: the offer is ready as soon as you apply.',
  MANUAL_REVIEW: 'You are eligible; a loan officer will review the application.',
  REJECT: 'This application would be declined.',
} as const;

function Calculator({ products }: { products: LoanProduct[] }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const accounts = useActiveAccounts();
  const [key] = useIdempotencyKey();
  const [loanType, setLoanType] = useState<LoanType>(products[0]?.loanType ?? 'PERSONAL');
  const product = products.find((p) => p.loanType === loanType) ?? products[0]!;
  const [amount, setAmount] = useState('300000');
  const [tenure, setTenure] = useState('24');
  const [accountId, setAccountId] = useState('');
  const [showSchedule, setShowSchedule] = useState(false);

  const parsedAmount = parseAmount(amount, { min: product.minAmount, max: product.maxAmount });
  const tenureMonths = Number(tenure);
  const tenureError = !Number.isInteger(tenureMonths) || tenureMonths < product.minTenureMonths || tenureMonths > product.maxTenureMonths
    ? `Between ${product.minTenureMonths} and ${product.maxTenureMonths} months` : undefined;
  const input = parsedAmount.ok && !tenureError ? { loanType, amount: parsedAmount.value, tenureMonths } : null;
  const debounced = useDebouncedValue(input, 400);
  const account = accounts.active.find((a) => String(a.id) === accountId) ?? accounts.active[0];

  const preview = useQuery({
    queryKey: ['loan-preview', debounced],
    queryFn: () => loanApi.preview(debounced!.loanType, debounced!.amount, debounced!.tenureMonths),
    enabled: debounced !== null,
    placeholderData: keepPreviousData,
  });

  const apply = useMutation({
    mutationFn: () => loanApi.apply({ ...input!, disbursementAccountId: account!.id }, key),
    onSuccess: (loan) => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.loans });
      void navigate(`/loans/${loan.id}`, { state: { justApplied: true } });
    },
  });

  const p = preview.data;
  const canApply = input && account && p && p.expectedOutcome !== 'REJECT' && !preview.isFetching;

  return (
    <div className="grid gap-6 xl:grid-cols-5">
      <Card title="Loan calculator" className="xl:col-span-2">
        <div className="space-y-4">
          <div className="grid grid-cols-3 gap-2">
            {products.map((pr) => (
              <button key={pr.loanType} type="button" onClick={() => setLoanType(pr.loanType)}
                      className={`rounded-lg p-3 text-left ring-1 transition ${pr.loanType === loanType ? 'bg-indigo-50 ring-indigo-500' : 'ring-slate-200 hover:bg-slate-50'}`}>
                <p className="text-sm font-semibold">{humanize(pr.loanType)}</p>
                <p className="text-xs text-slate-500">from {formatPercent(pr.baseRate)}</p>
              </button>
            ))}
          </div>
          <TextField label="Amount (₹)" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)}
                     error={!parsedAmount.ok ? parsedAmount.error : undefined}
                     hint={`${formatINR(product.minAmount)} – ${formatINR(product.maxAmount)}`} />
          <TextField label="Tenure (months)" inputMode="numeric" value={tenure} onChange={(e) => setTenure(e.target.value)}
                     error={tenureError} hint={tenureMonths ? tenureLabel(tenureMonths) : undefined} />
          <SelectField label="Disburse to" value={String(account?.id ?? '')} onChange={(e) => setAccountId(e.target.value)}
                       placeholder={accounts.active.length === 0 ? 'No active account' : undefined}
                       options={accounts.active.map((a) => ({ value: a.id, label: a.accountNumber }))} />
          <p className="text-xs text-slate-500">EMIs are auto-debited from this account on the 5th of every month.</p>
        </div>
      </Card>

      <Card title="Your offer" className="xl:col-span-3">
        {debounced === null ? <p className="text-sm text-slate-500">Fix the highlighted fields to see your offer.</p>
          : preview.isPending ? <LoadingBlock label="Checking your credit report…" />
          : preview.isError ? <ProblemAlert error={preview.error} />
          : p && (
            <div className={`space-y-4 ${preview.isFetching ? 'opacity-60' : ''}`}>
              <Alert tone={OUTCOME_TONE[p.expectedOutcome]} title={OUTCOME_TEXT[p.expectedOutcome]}>
                {p.reasons.length > 0 && <ul className="list-disc pl-5">{p.reasons.map((r) => <li key={r}>{r}</li>)}</ul>}
              </Alert>
              <div className="grid gap-4 sm:grid-cols-3">
                <div><p className="text-xs text-slate-500">Monthly EMI</p><p className="text-2xl font-bold tabular-nums">{formatINR(p.emi)}</p></div>
                <div><p className="text-xs text-slate-500">Interest rate</p><p className="text-2xl font-bold">{formatPercent(p.annualRate)}</p></div>
                <div><p className="text-xs text-slate-500">Total interest</p><p className="text-2xl font-bold tabular-nums">{formatINR(p.totalInterest)}</p></div>
              </div>
              <DetailList items={[
                ['Credit score', <span className="inline-flex items-center gap-2">{p.creditScore} <StatusBadge status={p.riskBand} /></span>],
                ['Existing EMIs', formatINR(p.existingEmis)],
                ['FOIR after this loan', <span className={p.foir !== null && p.foir > 0.5 ? 'text-rose-600' : ''}>{formatRatio(p.foir)} <span className="text-xs text-slate-500">(max 50%)</span></span>],
                ['Max eligible amount', formatINR(p.maxEligibleAmount)],
                ['Total payable', formatINR(p.totalPayable)],
              ]} />
              {p.schedule.length > 0 && (
                <>
                  <AmortizationChart schedule={p.schedule} />
                  <Button variant="ghost" size="sm" onClick={() => setShowSchedule((s) => !s)}>
                    {showSchedule ? 'Hide' : 'Show'} repayment schedule ({p.schedule.length} EMIs)
                  </Button>
                  {showSchedule && <ScheduleTable installments={p.schedule} />}
                </>
              )}
              <ProblemAlert error={apply.error} />
              <Button disabled={!canApply} loading={apply.isPending} onClick={() => apply.mutate()}>Apply for this loan</Button>
            </div>
          )}
      </Card>
    </div>
  );
}

function MyLoans() {
  const [page, setPage] = useState(0);
  const loans = useQuery({
    queryKey: [...queryKeys.loans, page],
    queryFn: () => loanApi.list(undefined, { page, size: 10, sort: 'createdAt,desc' }),
    placeholderData: keepPreviousData,
  });
  return (
    <Card title="My loans">
      <QueryState query={loans}>
        {(data) => data.content.length === 0 ? <EmptyState title="No loans yet" /> : (
          <>
            <TableWrap>
              <table className={t.table}>
                <thead><tr>
                  <th className={t.th}>Loan</th><th className={t.thRight}>Principal</th><th className={t.thRight}>EMI</th>
                  <th className={t.thRight}>Outstanding</th><th className={t.th}>Applied</th><th className={t.th}>Status</th>
                </tr></thead>
                <tbody className="divide-y divide-slate-100">
                  {data.content.map((l) => (
                    <tr key={l.id} className={t.row}>
                      <td className={t.td}>
                        <Link to={`/loans/${l.id}`} className="font-mono text-xs font-semibold text-indigo-600 hover:underline">{l.loanNumber}</Link>
                        <p className="text-xs text-slate-500">{humanize(l.loanType)} · {tenureLabel(l.tenureMonths)}</p>
                      </td>
                      <td className={t.tdRight}>{formatINR(l.principal)}</td>
                      <td className={t.tdRight}>{formatINR(l.emi)}</td>
                      <td className={t.tdRight}>{formatINR(l.outstandingPrincipal)}</td>
                      <td className={t.td}>{formatDate(l.appliedAt)}</td>
                      <td className={t.td}>
                        <StatusBadge status={l.status} />
                        {l.status === 'APPROVED' && <Link to={`/loans/${l.id}`} className="ml-2 text-xs font-medium text-indigo-600 hover:underline">Accept offer →</Link>}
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
  );
}

export function LoansPage() {
  const products = useQuery({ queryKey: queryKeys.loanProducts, queryFn: loanApi.products, staleTime: 5 * 60_000 });
  const score = useCreditScore();
  return (
    <>
      <PageHeader title="Loans" subtitle={score.data ? <>Credit score <b>{score.data.score}</b> · {humanize(score.data.band)} ({score.data.bureau})</> : 'Personal, car and home loans'} />
      <QueryState query={products}>{(list) => <Calculator products={list} />}</QueryState>
      <div className="mt-6"><MyLoans /></div>
    </>
  );
}
