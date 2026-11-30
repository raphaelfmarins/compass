"use client";

import { refreshPolicy } from "@/app/[locale]/admin/policy/actions";
import { usePolling } from "@/hooks/use-polling";
import type { PolicyFile } from "@/lib/api/types";
import { POLL_INTERVAL_MS, shouldPoll } from "@/lib/polling";

/** Re-reads the policy from the API, past the BFF cache, while draft files are processed or the draft is published. */
export function DraftPoller({ files, publishing = false }: { files: PolicyFile[]; publishing?: boolean }) {
  usePolling(shouldPoll(files, publishing), POLL_INTERVAL_MS, () => void refreshPolicy());
  return null;
}
