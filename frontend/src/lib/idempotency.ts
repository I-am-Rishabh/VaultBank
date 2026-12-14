import { useCallback, useState } from 'react';

/**
 * One Idempotency-Key per INTENDED payment. The key stays the same while the customer retries
 * the same submission (double-click, timeout, flaky network), so the backend executes it once.
 * Call rotate() after a success, or when the form changes, to start a new payment.
 */
export function useIdempotencyKey(): [string, () => void] {
  const [key, setKey] = useState(() => crypto.randomUUID());
  const rotate = useCallback(() => setKey(crypto.randomUUID()), []);
  return [key, rotate];
}
