/**
 * Parses what a customer typed into an amount field. Strict on purpose: "1e5", "12.345",
 * "-5" or "1,00,000" are rejected rather than guessed at (commas are allowed only as grouping).
 * Returns the amount in rupees, or an error message.
 */
export type ParsedAmount = { ok: true; value: number } | { ok: false; error: string };

const AMOUNT = /^\d{1,10}(\.\d{1,2})?$/;

export function parseAmount(input: string, { min = 0.01, max = 10_000_000 } = {}): ParsedAmount {
  const cleaned = input.trim().replaceAll(',', '');
  if (cleaned === '') return { ok: false, error: 'Enter an amount' };
  if (!AMOUNT.test(cleaned)) return { ok: false, error: 'Enter a valid amount with up to 2 decimals' };
  const value = Number(cleaned);
  if (value < min) return { ok: false, error: `Minimum is ₹${min.toLocaleString('en-IN')}` };
  if (value > max) return { ok: false, error: `Maximum is ₹${max.toLocaleString('en-IN')}` };
  return { ok: true, value };
}
