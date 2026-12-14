// Indian conventions: lakh/crore digit grouping (1,50,000.00) and the bank's time zone.
const BANK_TIME_ZONE = 'Asia/Kolkata';

const inr = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', minimumFractionDigits: 2 });
const inrCompact = new Intl.NumberFormat('en-IN', {
  style: 'currency', currency: 'INR', notation: 'compact', maximumFractionDigits: 1,
});
const dateFmt = new Intl.DateTimeFormat('en-IN', { day: '2-digit', month: 'short', year: 'numeric', timeZone: BANK_TIME_ZONE });
const dateTimeFmt = new Intl.DateTimeFormat('en-IN', {
  day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit', timeZone: BANK_TIME_ZONE,
});

export function formatINR(value: number | null | undefined): string {
  return value == null ? '—' : inr.format(value);
}

/** For chart axes: ₹1.5L, ₹2.3Cr */
export function formatINRCompact(value: number): string {
  return inrCompact.format(value);
}

export function formatPercent(value: number | null | undefined, digits = 2): string {
  return value == null ? '—' : `${value.toFixed(digits)}%`;
}

/** A FOIR ratio (0.2651) as a percentage (26.5%) */
export function formatRatio(value: number | null | undefined): string {
  return value == null ? '—' : `${(value * 100).toFixed(1)}%`;
}

/** Accepts an ISO date (2026-12-14) or instant. Plain dates are calendar dates: no time-zone shift. */
export function formatDate(value: string | null | undefined): string {
  if (!value) return '—';
  const date = /^\d{4}-\d{2}-\d{2}$/.test(value) ? new Date(`${value}T12:00:00+05:30`) : new Date(value);
  return dateFmt.format(date);
}

export function formatDateTime(value: string | null | undefined): string {
  return value ? dateTimeFmt.format(new Date(value)) : '—';
}

/** Today as an ISO date in the bank's time zone (for date inputs and "asOf"). */
export function todayIso(now: Date = new Date()): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: BANK_TIME_ZONE }).format(now); // en-CA yields YYYY-MM-DD
}

/** SAVINGS -> Savings, LOAN_DISBURSAL -> Loan disbursal */
export function humanize(value: string): string {
  const text = value.replaceAll('_', ' ').toLowerCase();
  return text.charAt(0).toUpperCase() + text.slice(1);
}

export function tenureLabel(months: number): string {
  const years = Math.floor(months / 12);
  const rest = months % 12;
  if (years === 0) return `${months} months`;
  const y = `${years} yr${years > 1 ? 's' : ''}`;
  return rest === 0 ? y : `${y} ${rest} mo`;
}
