import { describe, expect, it } from 'vitest';
import { formatINR, formatPercent, formatRatio, humanize, tenureLabel, todayIso } from './format';

describe('format', () => {
  it('formats rupees with Indian digit grouping', () => {
    expect(formatINR(1234567.5)).toBe('₹12,34,567.50');
    expect(formatINR(0)).toBe('₹0.00');
    expect(formatINR(null)).toBe('—');
  });

  it('formats rates and ratios', () => {
    expect(formatPercent(7.1)).toBe('7.10%');
    expect(formatRatio(0.2651)).toBe('26.5%');
    expect(formatRatio(null)).toBe('—');
  });

  it('humanizes enum names', () => {
    expect(humanize('LOAN_DISBURSAL')).toBe('Loan disbursal');
    expect(humanize('SAVINGS')).toBe('Savings');
  });

  it('labels tenures', () => {
    expect(tenureLabel(6)).toBe('6 months');
    expect(tenureLabel(12)).toBe('1 yr');
    expect(tenureLabel(30)).toBe('2 yrs 6 mo');
  });

  it('gives today in IST, which is already tomorrow late in the UTC evening', () => {
    expect(todayIso(new Date('2026-12-14T19:00:00Z'))).toBe('2026-12-15');
    expect(todayIso(new Date('2026-12-14T10:00:00Z'))).toBe('2026-12-14');
  });
});
