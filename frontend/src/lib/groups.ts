export const VISIBLE_GROUPS = 5;

/** Chips shown collapsed vs expanded, and how many are hidden behind "+N more". */
export function visibleGroups<T>(groups: T[], expanded: boolean, limit = VISIBLE_GROUPS): { shown: T[]; hidden: number } {
  if (expanded || groups.length <= limit) return { shown: groups, hidden: 0 };
  return { shown: groups.slice(0, limit), hidden: groups.length - limit };
}
