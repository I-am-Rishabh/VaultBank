import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import type { FormEvent } from 'react';
import { transactionsApi } from '../api/endpoints';
import type { Account, TransactionResult } from '../api/types';
import { queryKeys } from '../hooks/queries';
import { formatINR } from '../lib/format';
import { useIdempotencyKey } from '../lib/idempotency';
import { parseAmount } from '../lib/money';
import { ProblemAlert } from './QueryState';
import { Alert, Button, TextField } from './ui';

/**
 * Deposit or withdraw at the "counter". Mounted fresh each time its modal opens, so every
 * opening is a new payment with a new Idempotency-Key; retries inside one opening reuse it.
 */
export function MoneyForm({ mode, account, onDone }: { mode: 'deposit' | 'withdraw'; account: Account; onDone: () => void }) {
  const queryClient = useQueryClient();
  const [key] = useIdempotencyKey();
  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [touched, setTouched] = useState(false);
  const parsed = parseAmount(amount);

  const mutation = useMutation({
    mutationFn: (value: number) => (mode === 'deposit' ? transactionsApi.deposit : transactionsApi.withdraw)(
      account.id, value, description.trim() || undefined, key),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.accounts });
      void queryClient.invalidateQueries({ queryKey: queryKeys.history });
    },
  });

  function onSubmit(e: FormEvent) {
    e.preventDefault();
    setTouched(true);
    if (parsed.ok) mutation.mutate(parsed.value);
  }

  if (mutation.isSuccess) {
    const result: TransactionResult = mutation.data;
    return (
      <div className="space-y-4">
        <Alert tone="success" title={mode === 'deposit' ? 'Deposit successful' : 'Withdrawal successful'}>
          {formatINR(result.amount)} · new balance {formatINR(result.accountBalanceAfter)}
          <p className="mt-1 font-mono text-xs">Ref {result.reference}</p>
        </Alert>
        <div className="flex justify-end"><Button onClick={onDone}>Done</Button></div>
      </div>
    );
  }

  return (
    <form onSubmit={onSubmit} className="space-y-4" noValidate>
      <p className="text-sm text-slate-500">
        {account.accountNumber} · available {formatINR(account.balance)}
      </p>
      <TextField label="Amount (₹)" inputMode="decimal" autoFocus value={amount} onChange={(e) => setAmount(e.target.value)}
                 error={touched && !parsed.ok ? parsed.error : undefined} />
      <TextField label="Description (optional)" maxLength={140} value={description} onChange={(e) => setDescription(e.target.value)} />
      <ProblemAlert error={mutation.error} />
      <div className="flex justify-end gap-2">
        <Button variant="secondary" onClick={onDone}>Cancel</Button>
        <Button type="submit" loading={mutation.isPending}>{mode === 'deposit' ? 'Deposit' : 'Withdraw'}</Button>
      </div>
    </form>
  );
}
