import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { adminApi, fdApi, loanApi } from '../../api/endpoints';
import { ProblemAlert, QueryState } from '../../components/QueryState';
import { Button, Card, PageHeader, TableWrap, tableClasses as t } from '../../components/ui';
import { queryKeys } from '../../hooks/queries';
import { formatINR, formatPercent, humanize, tenureLabel } from '../../lib/format';

/** One editable rate cell: shows the value, edits inline, saves through the given call. */
/** max mirrors the backend's @DecimalMax for that rate. */
function RateEditor({ value, max, save, onSaved }: {
  value: number; max: number; save: (rate: number) => Promise<unknown>; onSaved: () => void;
}) {
  const [editing, setEditing] = useState(false);
  const [text, setText] = useState(value.toFixed(2));
  const rate = Number(text);
  const valid = text.trim() !== '' && Number.isFinite(rate) && rate > 0 && rate <= max && /^\d+(\.\d{1,2})?$/.test(text.trim());
  const mutation = useMutation({ mutationFn: () => save(rate), onSuccess: () => { setEditing(false); onSaved(); } });

  if (!editing) {
    return (
      <span className="inline-flex items-center gap-2">
        {formatPercent(value)}
        <Button size="sm" variant="ghost" onClick={() => { setText(value.toFixed(2)); mutation.reset(); setEditing(true); }}>Edit</Button>
      </span>
    );
  }
  return (
    <div className="inline-flex flex-col items-end gap-1">
      <span className="inline-flex items-center gap-2">
        <input aria-label="New rate" value={text} onChange={(e) => setText(e.target.value)} inputMode="decimal" autoFocus
               className={`w-20 rounded-md border-0 px-2 py-1 text-right text-sm ring-1 ${valid ? 'ring-slate-300' : 'ring-rose-400'}`} />
        <span className="text-sm">%</span>
        <Button size="sm" disabled={!valid} loading={mutation.isPending} onClick={() => mutation.mutate()}>Save</Button>
        <Button size="sm" variant="ghost" onClick={() => setEditing(false)}>Cancel</Button>
      </span>
      <ProblemAlert error={mutation.error} />
    </div>
  );
}

export function AdminRatesPage() {
  const queryClient = useQueryClient();
  const fdRates = useQuery({ queryKey: queryKeys.fdRates, queryFn: fdApi.rates });
  const products = useQuery({ queryKey: queryKeys.loanProducts, queryFn: loanApi.products });

  return (
    <>
      <PageHeader title="Rates" subtitle="Changes apply to new deposits and loans only; existing contracts keep their booked rate" />
      <div className="grid gap-6 xl:grid-cols-2">
        <Card title="Fixed deposit slabs">
          <QueryState query={fdRates}>
            {(slabs) => (
              <TableWrap>
                <table className={t.table}>
                  <thead><tr><th className={t.th}>Tenure</th><th className={t.thRight}>Rate</th><th className={t.thRight}>Senior</th></tr></thead>
                  <tbody className="divide-y divide-slate-100">
                    {slabs.map((s) => (
                      <tr key={s.id}>
                        <td className={t.td}>{tenureLabel(s.minTenureMonths)} – {tenureLabel(s.maxTenureMonths)}</td>
                        <td className={t.tdRight}>
                          <RateEditor value={s.annualRate} max={19.99} save={(r) => adminApi.updateFdRate(s.id, r)}
                                      onSaved={() => void queryClient.invalidateQueries({ queryKey: queryKeys.fdRates })} />
                        </td>
                        <td className={`${t.tdRight} text-slate-500`}>{formatPercent(s.seniorCitizenRate)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </TableWrap>
            )}
          </QueryState>
        </Card>
        <Card title="Loan base rates">
          <QueryState query={products}>
            {(list) => (
              <TableWrap>
                <table className={t.table}>
                  <thead><tr><th className={t.th}>Product</th><th className={t.th}>Limits</th><th className={t.thRight}>Base rate</th></tr></thead>
                  <tbody className="divide-y divide-slate-100">
                    {list.map((p) => (
                      <tr key={p.loanType}>
                        <td className={t.td}>{humanize(p.loanType)}</td>
                        <td className={`${t.td} text-xs text-slate-500`}>
                          {formatINR(p.minAmount)} – {formatINR(p.maxAmount)}<br />{p.minTenureMonths}–{p.maxTenureMonths} months
                        </td>
                        <td className={t.tdRight}>
                          <RateEditor value={p.baseRate} max={29.99} save={(r) => adminApi.updateLoanRate(p.loanType, r)}
                                      onSaved={() => void queryClient.invalidateQueries({ queryKey: queryKeys.loanProducts })} />
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </TableWrap>
            )}
          </QueryState>
          <p className="mt-3 text-xs text-slate-500">Risk premium on top: GOOD +1%, FAIR +2.5%.</p>
        </Card>
      </div>
    </>
  );
}
