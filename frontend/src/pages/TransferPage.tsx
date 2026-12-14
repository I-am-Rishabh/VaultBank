import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import type { FormEvent } from 'react';
import { Link } from 'react-router';
import { transactionsApi } from '../api/endpoints';
import { ProblemAlert, QueryState } from '../components/QueryState';
import { Alert, Button, Card, DetailList, EmptyState, PageHeader, SelectField, TextField } from '../components/ui';
import { queryKeys, useActiveAccounts } from '../hooks/queries';
import { formatDateTime, formatINR, humanize } from '../lib/format';
import { useIdempotencyKey } from '../lib/idempotency';
import { parseAmount } from '../lib/money';
import { isValidAccountNumber } from '../lib/validation';

const DAILY_LIMIT = 200_000;
const REVIEW_THRESHOLD = 100_000;

type Step = 'edit' | 'confirm';

export function TransferPage() {
  const queryClient = useQueryClient();
  const accounts = useActiveAccounts();
  const [key, rotateKey] = useIdempotencyKey();
  const [step, setStep] = useState<Step>('edit');
  const [fromId, setFromId] = useState('');
  const [to, setTo] = useState('');
  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [touched, setTouched] = useState(false);

  const from = accounts.active.find((a) => String(a.id) === fromId) ?? accounts.active[0];
  const toNumber = to.replace(/\s/g, '');
  const parsed = parseAmount(amount);
  const ownTarget = accounts.data?.some((a) => a.accountNumber === toNumber) ?? false;
  const errors = {
    to: !isValidAccountNumber(toNumber) ? 'Enter a valid 11-digit account number (check digit failed)'
      : toNumber === from?.accountNumber ? 'Choose a different account' : undefined,
    amount: !parsed.ok ? parsed.error
      : from && parsed.value > from.balance ? `Exceeds available balance of ${formatINR(from.balance)}` : undefined,
  };
  const valid = from && !errors.to && !errors.amount;
  const willBeHeld = parsed.ok && !ownTarget && parsed.value > REVIEW_THRESHOLD;

  const transfer = useMutation({
    mutationFn: () => transactionsApi.transfer(from!.id, toNumber, parsed.ok ? parsed.value : 0, description.trim() || undefined, key),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.accounts });
      void queryClient.invalidateQueries({ queryKey: queryKeys.history });
    },
  });

  function review(e: FormEvent) {
    e.preventDefault();
    setTouched(true);
    if (valid) setStep('confirm');
  }

  function startOver() {
    rotateKey(); // a NEW payment from here on
    transfer.reset();
    setStep('edit');
    setTo('');
    setAmount('');
    setDescription('');
    setTouched(false);
  }

  if (transfer.isSuccess) {
    const r = transfer.data;
    const held = r.status === 'PENDING_REVIEW';
    return (
      <>
        <PageHeader title="Transfer" />
        <Card className="max-w-xl">
          <Alert tone={held ? 'warning' : 'success'} title={held ? 'Transfer held for review' : 'Transfer successful'}>
            {held ? 'Above ₹1,00,000 to another customer: the amount has left your account and will reach the beneficiary once a bank officer approves it. If rejected, it is refunded.'
              : `${formatINR(r.amount)} sent to ${r.destinationAccountNumber}.`}
          </Alert>
          <div className="mt-4">
            <DetailList items={[
              ['Reference', <span className="font-mono text-xs">{r.reference}</span>],
              ['From', r.sourceAccountNumber], ['To', r.destinationAccountNumber], ['Amount', formatINR(r.amount)],
              ['Balance after', formatINR(r.accountBalanceAfter)], ['Status', humanize(r.status)], ['Time', formatDateTime(r.createdAt)],
            ]} />
          </div>
          <div className="mt-6 flex gap-2">
            <Button onClick={startOver}>Make another transfer</Button>
            <Link to="/history" className="inline-flex items-center px-3 text-sm font-medium text-indigo-600 hover:underline">View history</Link>
          </div>
        </Card>
      </>
    );
  }

  return (
    <>
      <PageHeader title="Transfer money" subtitle="To your own accounts or any VaultBank customer" />
      <QueryState query={accounts}>
        {() => accounts.active.length === 0 ? (
          <EmptyState title="No active account to send from"><Link to="/accounts" className="text-indigo-600 hover:underline">Open an account</Link></EmptyState>
        ) : (
          <div className="grid gap-6 lg:grid-cols-3">
            <Card className="lg:col-span-2" title={step === 'edit' ? 'Details' : 'Confirm transfer'}>
              {step === 'edit' ? (
                <form onSubmit={review} className="space-y-4" noValidate>
                  <SelectField label="From" value={String(from?.id ?? '')} onChange={(e) => setFromId(e.target.value)}
                               options={accounts.active.map((a) => ({ value: a.id, label: `${humanize(a.type)} ${a.accountNumber} · ${formatINR(a.balance)}` }))} />
                  <TextField label="To account number" inputMode="numeric" maxLength={14} value={to} onChange={(e) => setTo(e.target.value)}
                             error={touched ? errors.to : undefined}
                             hint={ownTarget ? 'Your own account: no limit, no review' : '11 digits; the last one is a check digit that catches typos'} />
                  {accounts.active.length > 1 && (
                    <div className="flex flex-wrap gap-2 text-xs">
                      <span className="text-slate-500">My accounts:</span>
                      {accounts.active.filter((a) => a.id !== from?.id).map((a) => (
                        <button key={a.id} type="button" onClick={() => setTo(a.accountNumber)} className="rounded bg-slate-100 px-2 py-0.5 font-mono hover:bg-slate-200">{a.accountNumber}</button>
                      ))}
                    </div>
                  )}
                  <TextField label="Amount (₹)" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)}
                             error={touched ? errors.amount : undefined} />
                  <TextField label="Note (optional)" maxLength={140} value={description} onChange={(e) => setDescription(e.target.value)} />
                  {willBeHeld && <Alert tone="warning">Transfers above ₹1,00,000 to other customers are held until a bank officer approves them.</Alert>}
                  <Button type="submit">Review transfer</Button>
                </form>
              ) : (
                <div className="space-y-4">
                  <DetailList items={[
                    ['From', from?.accountNumber], ['To', toNumber], ['Amount', <span className="text-lg">{formatINR(parsed.ok ? parsed.value : 0)}</span>],
                    ['Note', description.trim() || '—'], ['Type', ownTarget ? 'Between your accounts' : 'To another customer'],
                  ]} />
                  {willBeHeld && <Alert tone="warning">This transfer will be held for review.</Alert>}
                  <ProblemAlert error={transfer.error} />
                  <div className="flex gap-2">
                    <Button variant="secondary" onClick={() => { transfer.reset(); setStep('edit'); }} disabled={transfer.isPending}>Back</Button>
                    {/* A retry after an error reuses the same Idempotency-Key: the money moves at most once */}
                    <Button loading={transfer.isPending} onClick={() => transfer.mutate()}>Confirm and send</Button>
                  </div>
                </div>
              )}
            </Card>
            <Card title="Limits">
              <DetailList items={[
                ['Daily limit to others', formatINR(DAILY_LIMIT)],
                ['Officer review above', formatINR(REVIEW_THRESHOLD)],
                ['Own accounts', 'No limit'],
              ]} />
              <p className="mt-4 text-xs text-slate-500">
                Every transfer is a balanced double-entry journal. If your connection drops, retrying is safe: the
                request carries a unique key, so it can never be executed twice.
              </p>
            </Card>
          </div>
        )}
      </QueryState>
    </>
  );
}
