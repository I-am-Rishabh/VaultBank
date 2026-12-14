import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import type { FormEvent } from 'react';
import { fdApi } from '../api/endpoints';
import type { FixedDeposit, FdStatus, PayoutMode } from '../api/types';
import { ProblemAlert, QueryState } from '../components/QueryState';
import { StatusBadge } from '../components/StatusBadge';
import {
  Alert, Button, Card, DetailList, EmptyState, LoadingBlock, Modal, PageHeader, Pagination, SelectField, TableWrap,
  TextField, tableClasses as t,
} from '../components/ui';
import { useAuth } from '../auth/AuthContext';
import { queryKeys, useActiveAccounts } from '../hooks/queries';
import { useDebouncedValue } from '../hooks/useDebouncedValue';
import { formatDate, formatINR, formatPercent, humanize, tenureLabel } from '../lib/format';
import { useIdempotencyKey } from '../lib/idempotency';
import { parseAmount } from '../lib/money';

const TENURES = [6, 9, 12, 18, 24, 36, 48, 60]; // the rate slabs cover 6-60 months

function RatesCard() {
  const rates = useQuery({ queryKey: queryKeys.fdRates, queryFn: fdApi.rates, staleTime: 5 * 60_000 });
  return (
    <Card title="Interest rates (p.a.)">
      <QueryState query={rates}>
        {(slabs) => (
          <TableWrap>
            <table className={t.table}>
              <thead><tr><th className={t.th}>Tenure</th><th className={t.thRight}>Regular</th><th className={t.thRight}>Senior citizen</th></tr></thead>
              <tbody className="divide-y divide-slate-100">
                {slabs.map((s) => (
                  <tr key={s.id}>
                    <td className={t.td}>{tenureLabel(s.minTenureMonths)} – {tenureLabel(s.maxTenureMonths)}</td>
                    <td className={t.tdRight}>{formatPercent(s.annualRate)}</td>
                    <td className={`${t.tdRight} text-emerald-700`}>{formatPercent(s.seniorCitizenRate)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableWrap>
        )}
      </QueryState>
      <p className="mt-3 text-xs text-slate-500">Interest compounds quarterly. Premature withdrawal earns the booked rate − 1%.</p>
    </Card>
  );
}

function OpenFdCard() {
  const queryClient = useQueryClient();
  const { user } = useAuth();
  const accounts = useActiveAccounts();
  const [key, rotateKey] = useIdempotencyKey();
  const [accountId, setAccountId] = useState('');
  const [amount, setAmount] = useState('100000');
  const [tenure, setTenure] = useState('12');
  const [payoutMode, setPayoutMode] = useState<PayoutMode>('PAYOUT');
  const [touched, setTouched] = useState(false);
  const [opened, setOpened] = useState<FixedDeposit | null>(null);

  const source = accounts.active.find((a) => String(a.id) === accountId) ?? accounts.active[0];
  const parsed = parseAmount(amount, { min: 1000 });
  const amountError = !parsed.ok ? parsed.error
    : source && parsed.value > source.balance ? `Exceeds available balance of ${formatINR(source.balance)}` : undefined;
  const debounced = useDebouncedValue(parsed.ok ? parsed.value : null, 400);

  const quote = useQuery({
    queryKey: ['fd-quote', debounced, tenure],
    queryFn: () => fdApi.quote(debounced!, Number(tenure)),
    enabled: debounced !== null,
    placeholderData: keepPreviousData,
  });

  const open = useMutation({
    mutationFn: () => fdApi.open({ sourceAccountId: source!.id, amount: parsed.ok ? parsed.value : 0,
      tenureMonths: Number(tenure), payoutMode }, key),
    onSuccess: (fd) => {
      setOpened(fd);
      rotateKey();
      setTouched(false);
      void queryClient.invalidateQueries({ queryKey: queryKeys.fds });
      void queryClient.invalidateQueries({ queryKey: queryKeys.accounts });
      void queryClient.invalidateQueries({ queryKey: queryKeys.history });
    },
  });

  function onSubmit(e: FormEvent) {
    e.preventDefault();
    setTouched(true);
    setOpened(null);
    if (source && !amountError) open.mutate();
  }

  if (accounts.isPending) return <Card title="Open a fixed deposit"><LoadingBlock /></Card>;
  if (accounts.active.length === 0) {
    return <Card title="Open a fixed deposit"><EmptyState title="You need an active account to fund a deposit" /></Card>;
  }

  return (
    <Card title="Open a fixed deposit">
      <form onSubmit={onSubmit} className="grid gap-4 md:grid-cols-2" noValidate>
        <div className="space-y-4">
          <SelectField label="Fund from" value={String(source?.id ?? '')} onChange={(e) => setAccountId(e.target.value)}
                       options={accounts.active.map((a) => ({ value: a.id, label: `${a.accountNumber} · ${formatINR(a.balance)}` }))} />
          <TextField label="Amount (₹)" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)}
                     error={touched ? amountError : undefined} hint="Minimum ₹1,000" />
          <SelectField label="Tenure" value={tenure} onChange={(e) => setTenure(e.target.value)}
                       options={TENURES.map((m) => ({ value: m, label: tenureLabel(m) }))} />
          <SelectField label="At maturity" value={payoutMode} onChange={(e) => setPayoutMode(e.target.value as PayoutMode)}
                       options={[{ value: 'PAYOUT', label: 'Pay out to my account' }, { value: 'AUTO_RENEW', label: 'Auto-renew principal + interest' }]} />
        </div>
        <div className="rounded-lg bg-slate-50 p-4">
          <p className="mb-2 text-sm font-semibold text-slate-700">Your quote</p>
          {debounced === null ? <p className="text-sm text-slate-500">Enter a valid amount.</p>
            : quote.isPending ? <LoadingBlock />
            : quote.isError ? <ProblemAlert error={quote.error} />
            : (
              <>
                <p className="text-3xl font-bold tabular-nums text-emerald-700">{formatINR(quote.data.maturityAmount)}</p>
                <p className="mb-3 text-xs text-slate-500">at maturity on {formatDate(quote.data.maturityDate)}</p>
                <DetailList items={[
                  ['Rate', <>{formatPercent(quote.data.annualRate)}{quote.data.seniorCitizenBonus > 0 && <span className="ml-1 text-xs text-emerald-700">(incl. +{formatPercent(quote.data.seniorCitizenBonus)} senior)</span>}</>],
                  ['Interest earned', formatINR(quote.data.interestEarned)],
                ]} />
              </>
            )}
          {user?.seniorCitizen && <p className="mt-3 text-xs text-emerald-700">Senior citizen bonus applied automatically.</p>}
        </div>
        <div className="space-y-3 md:col-span-2">
          <ProblemAlert error={open.error} />
          {opened && <Alert tone="success" title={`Deposit ${opened.fdNumber} opened`}>{formatINR(opened.principal)} for {tenureLabel(opened.tenureMonths)} at {formatPercent(opened.annualRate)}; matures {formatDate(opened.maturityDate)}.</Alert>}
          <Button type="submit" loading={open.isPending}>Open deposit</Button>
        </div>
      </form>
    </Card>
  );
}

/** Shows the server's quote first; confirming uses one Idempotency-Key for this dialog. */
function WithdrawDialog({ fd, onClose }: { fd: FixedDeposit; onClose: () => void }) {
  const queryClient = useQueryClient();
  const [key] = useIdempotencyKey();
  const quote = useQuery({ queryKey: ['fd-withdrawal-quote', fd.id], queryFn: () => fdApi.withdrawalQuote(fd.id), gcTime: 0 });
  const withdraw = useMutation({
    mutationFn: () => fdApi.withdraw(fd.id, key),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.fds });
      void queryClient.invalidateQueries({ queryKey: queryKeys.accounts });
      void queryClient.invalidateQueries({ queryKey: queryKeys.history });
    },
  });

  if (withdraw.isSuccess) {
    return (
      <div className="space-y-4">
        <Alert tone="success" title="Deposit closed">{formatINR(withdraw.data.amountPaid)} credited to {withdraw.data.linkedAccountNumber}.</Alert>
        <div className="flex justify-end"><Button onClick={onClose}>Done</Button></div>
      </div>
    );
  }
  return (
    <QueryState query={quote}>
      {(q) => (
        <div className="space-y-4">
          <Alert tone="warning">Closing early earns {formatPercent(q.effectiveRate)} instead of {formatPercent(q.bookedRate)}.</Alert>
          <DetailList items={[
            ['Principal', formatINR(q.principal)], ['Held for', `${q.daysHeld} days`], ['Interest now', formatINR(q.interest)],
            ['You receive', <span className="text-lg">{formatINR(q.payoutAmount)}</span>],
            ['If held to maturity', <span className="text-slate-500">{formatINR(q.principal + q.interestAtMaturity)}</span>],
          ]} />
          <ProblemAlert error={withdraw.error} />
          <div className="flex justify-end gap-2">
            <Button variant="secondary" onClick={onClose}>Keep deposit</Button>
            <Button variant="danger" loading={withdraw.isPending} onClick={() => withdraw.mutate()}>Withdraw now</Button>
          </div>
        </div>
      )}
    </QueryState>
  );
}

function MyDeposits() {
  const [status, setStatus] = useState<FdStatus | ''>('');
  const [page, setPage] = useState(0);
  const [closing, setClosing] = useState<FixedDeposit | null>(null);
  const fds = useQuery({
    queryKey: [...queryKeys.fds, status, page],
    queryFn: () => fdApi.list(status || undefined, { page, size: 10, sort: 'createdAt,desc' }),
    placeholderData: keepPreviousData,
  });
  return (
    <Card title="My deposits" actions={
      <select aria-label="Filter by status" className="rounded-lg border-0 py-1.5 text-sm ring-1 ring-slate-300" value={status}
              onChange={(e) => { setStatus(e.target.value as FdStatus | ''); setPage(0); }}>
        <option value="">All</option>
        {(['ACTIVE', 'MATURED', 'RENEWED', 'PREMATURELY_CLOSED'] as const).map((s) => <option key={s} value={s}>{humanize(s)}</option>)}
      </select>
    }>
      <QueryState query={fds}>
        {(data) => data.content.length === 0 ? <EmptyState title="No deposits yet" /> : (
          <>
            <TableWrap>
              <table className={t.table}>
                <thead><tr>
                  <th className={t.th}>FD</th><th className={t.thRight}>Principal</th><th className={t.thRight}>Rate</th>
                  <th className={t.th}>Tenure</th><th className={t.th}>Maturity</th><th className={t.thRight}>At maturity</th>
                  <th className={t.th}>Status</th><th className={t.th} />
                </tr></thead>
                <tbody className="divide-y divide-slate-100">
                  {data.content.map((fd) => (
                    <tr key={fd.id} className={t.row}>
                      <td className={t.td}>
                        <p className="font-mono text-xs font-semibold">{fd.fdNumber}</p>
                        <p className="text-xs text-slate-500">{humanize(fd.payoutMode)}{fd.renewedFromFdNumber && ` · from ${fd.renewedFromFdNumber}`}</p>
                      </td>
                      <td className={t.tdRight}>{formatINR(fd.principal)}</td>
                      <td className={t.tdRight}>{formatPercent(fd.annualRate)}</td>
                      <td className={t.td}>{tenureLabel(fd.tenureMonths)}</td>
                      <td className={t.td}>{formatDate(fd.maturityDate)}</td>
                      <td className={t.tdRight}>{formatINR(fd.amountPaid ?? fd.maturityAmount)}</td>
                      <td className={t.td}><StatusBadge status={fd.status} /></td>
                      <td className={t.td}>{fd.status === 'ACTIVE' && <Button size="sm" variant="ghost" onClick={() => setClosing(fd)}>Withdraw</Button>}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </TableWrap>
            <Pagination page={data} onChange={setPage} />
          </>
        )}
      </QueryState>
      <Modal open={closing !== null} title={`Withdraw ${closing?.fdNumber ?? ''} early`} onClose={() => setClosing(null)}>
        {closing && <WithdrawDialog key={closing.id} fd={closing} onClose={() => setClosing(null)} />}
      </Modal>
    </Card>
  );
}

export function FixedDepositsPage() {
  return (
    <>
      <PageHeader title="Fixed deposits" subtitle="Lock in a guaranteed return" />
      <div className="grid gap-6 xl:grid-cols-3">
        <div className="xl:col-span-2"><OpenFdCard /></div>
        <RatesCard />
      </div>
      <div className="mt-6"><MyDeposits /></div>
    </>
  );
}
