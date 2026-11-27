"use client";

import { useRouter } from "next/navigation";
import { usePolling } from "@/hooks/use-polling";
import type { PolicyFile } from "@/lib/api/types";
import { POLL_INTERVAL_MS, shouldPoll } from "@/lib/polling";

/** Re-renders the page from the server while draft files are being processed. */
export function DraftPoller({ files }: { files: PolicyFile[] }) {
  const router = useRouter();
  usePolling(shouldPoll(files), POLL_INTERVAL_MS, () => router.refresh());
  return null;
}
