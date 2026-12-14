import { describe, expect, it } from 'vitest';
import { parseAmount } from './money';

describe('parseAmount', () => {
  it.each([
    ['100', 100], ['100.5', 100.5], ['0.01', 0.01], ['1,00,000', 100000], ['  2500.75 ', 2500.75],
  ])('accepts %s', (input, expected) => {
    expect(parseAmount(input)).toEqual({ ok: true, value: expected });
  });

  it.each(['', 'abc', '1e5', '-5', '12.345', '10.', '.5', '1 000'])('rejects %j', (input) => {
    expect(parseAmount(input).ok).toBe(false);
  });

  it('enforces min and max', () => {
    expect(parseAmount('999', { min: 1000 })).toEqual({ ok: false, error: 'Minimum is ₹1,000' });
    expect(parseAmount('5000001', { max: 5_000_000 })).toEqual({ ok: false, error: 'Maximum is ₹50,00,000' });
    expect(parseAmount('0')).toMatchObject({ ok: false });
  });
});
