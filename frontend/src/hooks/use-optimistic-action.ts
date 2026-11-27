"use client";

import { useTranslations } from "next-intl";
import { useOptimistic, useState, useTransition } from "react";
import type { ActionResult } from "@/lib/action-result";

/**
 * Runs a Server Action in a transition and reports it as running at once (optimistic).
 * The optimistic state ends with the transition: on success the refreshed page replaces it, on error it rolls back
 * and `error` explains why.
 */
export function useOptimisticAction() {
  const tc = useTranslations("common");
  const [running, setRunning] = useOptimistic(false);
  const [error, setError] = useState<string>();
  const [, startTransition] = useTransition();

  const run = (action: () => Promise<ActionResult>, optimistic?: () => void) =>
    startTransition(async () => {
      setError(undefined);
      setRunning(true);
      optimistic?.();
      const result = await action();
      if (result.error) setError(tc("error"));
    });

  return { running, error, run };
}
