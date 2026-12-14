import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { authApi } from '../api/endpoints';
import { AuditTable } from '../components/AuditTable';
import { QueryState } from '../components/QueryState';
import { StatusBadge } from '../components/StatusBadge';
import { Badge, Card, DetailList, EmptyState, PageHeader, Pagination } from '../components/ui';
import { queryKeys, useCreditScore } from '../hooks/queries';
import { formatDate, formatDateTime, formatINR } from '../lib/format';

export function ProfilePage() {
  const me = useQuery({ queryKey: ['me'], queryFn: authApi.me });
  const score = useCreditScore();
  const [page, setPage] = useState(0);
  const activity = useQuery({
    queryKey: [...queryKeys.activity, page],
    queryFn: () => authApi.myActivity({ page, size: 15, sort: 'occurredAt,desc' }),
    placeholderData: keepPreviousData,
  });

  return (
    <>
      <PageHeader title="Profile & security" />
      <div className="grid gap-6 lg:grid-cols-3">
        <Card title="Your details" className="lg:col-span-2">
          <QueryState query={me}>
            {(u) => (
              <DetailList items={[
                ['Name', <span>{u.fullName} {u.seniorCitizen && <Badge tone="green">Senior citizen</Badge>}</span>],
                ['Email', u.email], ['Phone', u.phone], ['PAN', <span className="font-mono">{u.maskedPan}</span>],
                ['Date of birth', `${formatDate(u.dateOfBirth)} (age ${u.age})`],
                ['Monthly income', formatINR(u.monthlyIncome)], ['Member since', formatDate(u.memberSince)],
              ]} />
            )}
          </QueryState>
        </Card>
        <Card title="Credit report">
          <QueryState query={score}>
            {(s) => (
              <DetailList items={[
                ['Score', <span className="text-lg">{s.score}</span>], ['Band', <StatusBadge status={s.band} />],
                ['Missed EMIs', s.missedPayments], ['Bureau', s.bureau], ['As of', formatDateTime(s.asOf)],
              ]} />
            )}
          </QueryState>
        </Card>
      </div>
      <div className="mt-6">
        <Card title="Recent activity">
          <p className="mb-4 text-sm text-slate-500">Sign-ins and money movements on your profile. Don't recognise something? Change your password and contact the bank.</p>
          <QueryState query={activity}>
            {(data) => data.content.length === 0 ? <EmptyState title="No activity yet" /> : (
              <><AuditTable entries={data.content} /><Pagination page={data} onChange={setPage} /></>
            )}
          </QueryState>
        </Card>
      </div>
    </>
  );
}
