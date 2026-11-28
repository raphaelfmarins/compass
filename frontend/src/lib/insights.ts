import { z } from "zod";
import type { Country, Insights, InsightsPeriod } from "./api/types";
import { COUNTRIES } from "./api/types";

export const INSIGHTS_PATH = "/admin/insights";
export const PERIODS: InsightsPeriod[] = ["P4W", "P12W", "P6M", "P12M"];
export const DEFAULT_PERIOD: InsightsPeriod = "P4W";

export type InsightsParams = { country?: Country; period: InsightsPeriod };
export type InsightsQuery = { country?: string | string[]; period?: string | string[] };

/** Anything unknown or repeated falls back to all countries and the default period. */
const insightsQuery = z.object({
  country: z.enum(COUNTRIES).optional().catch(undefined),
  period: z.enum(PERIODS).catch(DEFAULT_PERIOD).default(DEFAULT_PERIOD),
});

/** URL search params to Insights filters. Server-side only, so Zod stays out of the client bundle. */
export function parseInsightsQuery(query: InsightsQuery): InsightsParams {
  const { country, period } = insightsQuery.parse(query);
  return { ...(country && { country }), period };
}

export function insightsHref(current: InsightsParams, patch: Partial<InsightsParams>): string {
  const { country, period } = { ...current, ...patch };
  const query = new URLSearchParams();
  if (country) query.set("country", country);
  if (period && period !== DEFAULT_PERIOD) query.set("period", period);
  const qs = query.toString();
  return qs ? `${INSIGHTS_PATH}?${qs}` : INSIGHTS_PATH;
}

/** Whole percent of the total; undefined when either count is hidden. */
export function percentOf(count: number | undefined, total: number | undefined): string | undefined {
  if (count === undefined || total === undefined) return undefined;
  return `${total === 0 ? 0 : Math.round((count * 100) / total)}%`;
}

export function signedPercent(value: number): string {
  return `${value > 0 ? "+" : ""}${value}%`;
}

/** Bar width in percent of the largest shown count; hidden counts get no bar. */
export function shareOfMax(count: number | undefined, counts: (number | undefined)[]): number {
  const max = Math.max(0, ...counts.filter((c): c is number => c !== undefined));
  return count === undefined || max === 0 ? 0 : Math.round((count * 100) / max);
}

/** Height of the tallest bar, in px. */
const CHART_HEIGHT = 190;
const MAX_LABELS = 12;

export type ChartBar = { label?: string; total?: number; heights: { solved: number; hr: number; unknown: number } };

/**
 * Stacked weekly bars, scaled to the tallest week. Hidden counts have no height. With more than MAX_LABELS weeks,
 * totals are left out and only every few weeks are labelled, always including the current one.
 */
export function chart(weeks: Insights["weeks"]): { bars: ChartBar[]; showTotals: boolean } {
  const sizeOf = (week: Insights["weeks"][number]) =>
    week.total ?? (week.outcomes.solvedByManagers ?? 0) + (week.outcomes.broughtToHr ?? 0) + (week.outcomes.notKnown ?? 0);
  const max = Math.max(0, ...weeks.map(sizeOf));
  const height = (count?: number) => (count && max ? Math.round((count * CHART_HEIGHT) / max) : 0);
  const step = Math.ceil(weeks.length / MAX_LABELS);
  const bars = weeks.map((week, index) => ({
    label: (weeks.length - 1 - index) % step === 0 ? `W${week.week.split("-W")[1]}` : undefined,
    total: week.total,
    heights: {
      solved: height(week.outcomes.solvedByManagers),
      hr: height(week.outcomes.broughtToHr),
      unknown: height(week.outcomes.notKnown),
    },
  }));
  return { bars, showTotals: weeks.length <= MAX_LABELS };
}
