import type { UseQueryResult } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { toProblem } from '../api/errors';
import { Alert, LoadingBlock } from './ui';

/** Loading spinner / error message / content, the same way on every screen. */
export function QueryState<T>({ query, children }: { query: UseQueryResult<T>; children: (data: T) => ReactNode }) {
  if (query.isPending) return <LoadingBlock />;
  if (query.isError) return <Alert tone="error" title="Could not load this">{toProblem(query.error).message}</Alert>;
  return <>{children(query.data)}</>;
}

export function ProblemAlert({ error }: { error: unknown }) {
  if (!error) return null;
  return <Alert tone="error">{toProblem(error).message}</Alert>;
}
