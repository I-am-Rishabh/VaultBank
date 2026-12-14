import type { StatementEntry } from '../api/types';
import { formatDateTime, formatINR, humanize } from '../lib/format';
import { StatusBadge } from './StatusBadge';

/** Credits in green with "+", debits with "−", the way a passbook reads. */
export function TransactionList({ entries }: { entries: StatementEntry[] }) {
  return (
    <ul className="divide-y divide-slate-100">
      {entries.map((e) => {
        const credit = e.direction === 'CREDIT';
        return (
          <li key={e.entryId} className="flex items-center justify-between gap-4 py-3">
            <div className="min-w-0">
              <p className="truncate text-sm font-medium text-slate-900">
                {e.description ?? humanize(e.type)}
              </p>
              <p className="text-xs text-slate-500">
                {formatDateTime(e.createdAt)} · {e.accountNumber}
                {e.counterpartyAccountNumber && <> {credit ? '←' : '→'} {e.counterpartyAccountNumber}</>}
              </p>
            </div>
            <div className="shrink-0 text-right">
              <p className={`text-sm font-semibold tabular-nums ${credit ? 'text-emerald-600' : 'text-slate-900'}`}>
                {credit ? '+' : '−'}{formatINR(e.amount)}
              </p>
              {e.status !== 'COMPLETED' && <StatusBadge status={e.status} />}
            </div>
          </li>
        );
      })}
    </ul>
  );
}
