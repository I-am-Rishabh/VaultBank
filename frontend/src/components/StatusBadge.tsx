import { humanize } from '../lib/format';
import { Badge } from './ui';
import type { BadgeTone } from './ui';

const TONE_BY_STATUS: Record<string, BadgeTone> = {
  ACTIVE: 'green', COMPLETED: 'green', PAID: 'green', APPROVED: 'green', MATURED: 'blue', DISBURSED: 'indigo',
  CLOSED: 'slate', RENEWED: 'blue', PREMATURELY_CLOSED: 'slate',
  PENDING: 'slate', PENDING_REVIEW: 'amber', UNDER_REVIEW: 'amber', APPLIED: 'amber',
  FROZEN: 'red', REJECTED: 'red', OVERDUE: 'red',
  EXCELLENT: 'green', GOOD: 'blue', FAIR: 'amber', POOR: 'red',
};

export function StatusBadge({ status }: { status: string }) {
  return <Badge tone={TONE_BY_STATUS[status] ?? 'slate'}>{humanize(status)}</Badge>;
}
