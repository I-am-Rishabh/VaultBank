import type { Installment } from '../api/types';
import { formatDate, formatINR } from '../lib/format';
import { StatusBadge } from './StatusBadge';
import { TableWrap, tableClasses as t } from './ui';

export function ScheduleTable({ installments }: { installments: Installment[] }) {
  const tracked = installments.some((i) => i.status !== null);
  return (
    <TableWrap>
      <div className="max-h-96 overflow-y-auto">
        <table className={t.table}>
          <thead className="sticky top-0 bg-white"><tr>
            <th className={t.th}>#</th><th className={t.th}>Due</th><th className={t.thRight}>EMI</th>
            <th className={t.thRight}>Principal</th><th className={t.thRight}>Interest</th><th className={t.thRight}>Balance</th>
            {tracked && <th className={t.th}>Status</th>}
          </tr></thead>
          <tbody className="divide-y divide-slate-100">
            {installments.map((i) => (
              <tr key={i.number} className={i.status === 'OVERDUE' ? 'bg-rose-50' : undefined}>
                <td className={t.td}>{i.number}</td>
                <td className={t.td}>{formatDate(i.dueDate)}</td>
                <td className={t.tdRight}>{formatINR(i.emi)}</td>
                <td className={t.tdRight}>{formatINR(i.principal)}</td>
                <td className={t.tdRight}>{formatINR(i.interest)}</td>
                <td className={t.tdRight}>{formatINR(i.closingBalance)}</td>
                {tracked && (
                  <td className={t.td}>
                    {i.status && <StatusBadge status={i.status} />}
                    {i.lateFee ? <span className="ml-1 text-xs text-rose-600">+{formatINR(i.lateFee)} fee</span> : null}
                    {i.paidOn && <span className="ml-1 text-xs text-slate-500">{formatDate(i.paidOn)}</span>}
                  </td>
                )}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </TableWrap>
  );
}
