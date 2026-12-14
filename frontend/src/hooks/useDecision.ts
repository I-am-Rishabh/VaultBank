import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { queryKeys } from './queries';

/**
 * State for "pick a row, pick an action, give a reason, confirm" admin flows.
 * The decision is applied with the reason; on success every admin query is refreshed.
 */
export function useDecision<T, A extends string>(run: (target: T, action: A, remarks: string) => Promise<unknown>) {
  const queryClient = useQueryClient();
  const [pending, setPending] = useState<{ target: T; action: A } | null>(null);
  const mutation = useMutation({
    mutationFn: ({ target, action, remarks }: { target: T; action: A; remarks: string }) => run(target, action, remarks),
    onSuccess: () => {
      setPending(null);
      void queryClient.invalidateQueries({ queryKey: queryKeys.admin });
    },
  });
  return {
    pending,
    open: (target: T, action: A) => { mutation.reset(); setPending({ target, action }); },
    close: () => setPending(null),
    confirm: (remarks: string) => { if (pending) mutation.mutate({ ...pending, remarks }); },
    mutation,
  };
}
