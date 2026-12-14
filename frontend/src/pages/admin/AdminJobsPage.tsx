import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { adminApi } from '../../api/endpoints';
import { ProblemAlert } from '../../components/QueryState';
import { Alert, Button, Card, DetailList, PageHeader, TextField } from '../../components/ui';
import { formatDate } from '../../lib/format';

function JobCard<R extends { businessDate: string }>({ title, schedule, description, run, rows, asOf }: {
  title: string; schedule: string; description: string; asOf: string;
  run: (asOf?: string) => Promise<R>; rows: (r: R) => Array<[string, number]>;
}) {
  const queryClient = useQueryClient();
  const mutation = useMutation({ mutationFn: () => run(asOf || undefined), onSuccess: () => void queryClient.invalidateQueries() });
  return (
    <Card title={title}>
      <p className="mb-1 text-sm text-slate-600">{description}</p>
      <p className="mb-4 text-xs text-slate-500">Scheduled: {schedule}. Safe to re-run: already-processed items are skipped.</p>
      <Button loading={mutation.isPending} onClick={() => mutation.mutate()}>Run now{asOf && ` as of ${formatDate(asOf)}`}</Button>
      <div className="mt-4 space-y-3">
        <ProblemAlert error={mutation.error} />
        {mutation.isSuccess && (
          <Alert tone="success" title={`Completed for ${formatDate(mutation.data.businessDate)}`}>
            <DetailList items={rows(mutation.data)} />
          </Alert>
        )}
      </div>
    </Card>
  );
}

export function AdminJobsPage() {
  const [asOf, setAsOf] = useState('');
  return (
    <>
      <PageHeader title="Batch jobs" subtitle="Run the nightly jobs on demand" />
      <Card className="mb-6">
        <div className="max-w-xs">
          <TextField label="Business date (optional)" type="date" value={asOf} onChange={(e) => setAsOf(e.target.value)}
                     hint="Demo time travel: only accepted when DEMO_TIME_TRAVEL_ENABLED=true on the server" />
        </div>
      </Card>
      <div className="grid gap-6 lg:grid-cols-2">
        <JobCard title="FD maturity" schedule="daily at 00:05" asOf={asOf} run={adminApi.runFdMaturity}
                 description="Pays out matured deposits or renews them, according to each deposit's payout mode."
                 rows={(r) => [['Paid out', r.paidOut], ['Renewed', r.renewed], ['Failed', r.failed]]} />
        <JobCard title="EMI auto-debit" schedule="daily at 06:00" asOf={asOf} run={adminApi.runEmis}
                 description="Debits due EMIs; a missed EMI incurs the late fee and a credit-score penalty."
                 rows={(r) => [['Loans processed', r.loansProcessed], ['EMIs paid', r.installmentsPaid],
                   ['EMIs missed', r.installmentsMissed], ['Loans closed', r.loansClosed], ['Failed', r.failed]]} />
      </div>
    </>
  );
}
