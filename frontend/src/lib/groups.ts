import type { ManagerGroup } from "./api/types";

export const VISIBLE_GROUPS = 5;

/** Chips shown collapsed vs expanded, and how many are hidden behind "+N more". */
export function visibleGroups<T>(groups: T[], expanded: boolean, limit = VISIBLE_GROUPS): { shown: T[]; hidden: number } {
  if (expanded || groups.length <= limit) return { shown: groups, hidden: 0 };
  return { shown: groups.slice(0, limit), hidden: groups.length - limit };
}

export type GroupChange = { disable: string } | { enable: ManagerGroup[] };

/** Manager groups after an enable or disable, applied optimistically before the API confirms. */
export function applyGroupChange(groups: ManagerGroup[], change: GroupChange): ManagerGroup[] {
  if ("disable" in change) return groups.filter((group) => group.email !== change.disable);
  const added = change.enable.filter((group) => !groups.some((existing) => existing.email === group.email));
  return [...groups, ...added];
}
