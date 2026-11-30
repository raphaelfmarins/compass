"use client";

import { useOptimistic, useState, useTransition } from "react";
import { runSituationAction } from "@/app/[locale]/(manager)/actions";
import { useErrorMessage } from "@/hooks/use-error-message";
import type { SituationSummary } from "@/lib/api/types";
import { applySituationAction, type SituationAction } from "@/lib/situations";

/**
 * Pin, rename, done, reopen and delete, applied to the list at once (optimistic). The Server Action re-renders
 * the page with the manager's fresh data, so it replaces the optimistic list; on error it rolls back. `onApplied` lets a
 * caller keep client-held rows (pages loaded with Load more) in step.
 */
export function useSituationActions(items: SituationSummary[], onApplied?: (action: SituationAction) => void) {
  const errorMessage = useErrorMessage();
  const [optimistic, apply] = useOptimistic(items, applySituationAction);
  const [error, setError] = useState<string>();
  const [, startTransition] = useTransition();

  const run = (action: SituationAction, after?: () => void) =>
    startTransition(async () => {
      setError(undefined);
      apply(action);
      const result = await runSituationAction(action);
      if (result.error) return setError(errorMessage(result.error));
      onApplied?.(action);
      after?.();
    });

  return { items: optimistic, run, error };
}
