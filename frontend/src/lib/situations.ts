import type { Outcome, SituationSummary } from "./api/types";

export type SituationAction =
  | { type: "pin"; id: string; pinned: boolean }
  | { type: "rename"; id: string; title: string }
  | { type: "done"; id: string; outcome: Outcome }
  | { type: "reopen"; id: string }
  | { type: "delete"; id: string };

const byLastActivity = (a: SituationSummary, b: SituationSummary) => Date.parse(b.lastActivityAt) - Date.parse(a.lastActivityAt);

const isDone = (situation: SituationSummary) => situation.status === "DONE";

/** All situations: pinned and open ones (done ones never show as pinned), then done, each by last activity. */
export function groupSituations(items: SituationSummary[]) {
  const sorted = [...items].sort(byLastActivity);
  return {
    pinned: sorted.filter((s) => s.pinned && !isDone(s)),
    open: sorted.filter((s) => !s.pinned && !isDone(s)),
    done: sorted.filter(isDone),
  };
}

export const RECENTS_LIMIT = 4;

/** Sidebar recents: open situations, pinned first, at most RECENTS_LIMIT. */
export function recentSituations(items: SituationSummary[], limit = RECENTS_LIMIT): SituationSummary[] {
  const { pinned, open } = groupSituations(items);
  return [...pinned, ...open].slice(0, limit);
}

/** Optimistic list update for a row action, applied before the API confirms it. */
export function applySituationAction(items: SituationSummary[], action: SituationAction): SituationSummary[] {
  if (action.type === "delete") return items.filter((s) => s.id !== action.id);
  return items.map((s) => (s.id === action.id ? { ...s, ...patchOf(action) } : s));
}

function patchOf(action: Exclude<SituationAction, { type: "delete" }>): Partial<SituationSummary> {
  switch (action.type) {
    case "pin":
      return { pinned: action.pinned };
    case "rename":
      return { title: action.title };
    case "done":
      return { status: "DONE", outcome: action.outcome };
    case "reopen":
      return { status: "OPEN", outcome: undefined };
  }
}
