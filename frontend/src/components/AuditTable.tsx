import type { AuditEntry } from '../api/types';
import { formatDateTime, formatINR, humanize } from '../lib/format';
import { Badge } from './ui';
import type { BadgeTone } from './ui';
import { TableWrap, tableClasses as t } from './ui';

function toneFor(action: string): BadgeTone {
  if (/FAILED|REUSE|REJECTED|MISSED|DISABLED|FROZEN/.test(action)) return 'red';
  if (/HELD|PREMATURE|RATE_CHANGED/.test(action)) return 'amber';
  if (/LOGIN|LOGOUT|REGISTER/.test(action)) return 'slate';
  if (action === 'JOB_RUN') return 'blue';
  return 'green';
}

export function AuditTable({ entries, showActor = false }: { entries: AuditEntry[]; showActor?: boolean }) {
  return (
    <TableWrap>
      <table className={t.table}>
        <thead><tr>
          <th className={t.th}>When</th>{showActor && <th className={t.th}>Actor</th>}<th className={t.th}>Action</th>
          <th className={t.th}>Entity</th><th className={t.thRight}>Amount</th><th className={t.th}>Details</th><th className={t.th}>IP</th>
        </tr></thead>
        <tbody className="divide-y divide-slate-100">
          {entries.map((e) => (
            <tr key={e.id} className={t.row}>
              <td className={`${t.td} whitespace-nowrap`}>{formatDateTime(e.occurredAt)}</td>
              {showActor && <td className={t.td}>{e.actorEmail ?? <span className="text-slate-400">system</span>}</td>}
              <td className={t.td}><Badge tone={toneFor(e.action)}>{humanize(e.action)}</Badge></td>
              <td className={t.td}>
                <span className="text-xs text-slate-500">{humanize(e.entityType)}</span>
                {e.entityId && <span className="ml-1 font-mono text-xs">{e.entityId}</span>}
              </td>
              <td className={t.tdRight}>{e.amount == null ? '' : formatINR(e.amount)}</td>
              <td className={`${t.td} max-w-xs truncate text-xs text-slate-600`} title={e.details ?? undefined}>{e.details}</td>
              <td className={`${t.td} font-mono text-xs text-slate-500`} title={e.userAgent ?? undefined}>{e.ipAddress}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </TableWrap>
  );
}
