import type { PolicyFile } from "./api/types";

export const POLL_INTERVAL_MS = 3000;

/** Keep polling while any draft file is still waiting or being processed. */
export function shouldPoll(files: PolicyFile[]): boolean {
  return files.some((f) => f.status === "QUEUED" || f.status === "PROCESSING");
}
