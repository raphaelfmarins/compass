import type { Country, RolloutRequest } from "./api/types";

/** Activation date per country as YYYY-MM-DD; null means "Now". */
export type RolloutDates = Partial<Record<Country, string | null>>;

export function defaultRolloutDates(countries: Country[]): RolloutDates {
  return Object.fromEntries(countries.map((c) => [c, null]));
}

/** Dates are activated at 00:00 UTC; "Now" omits activatesAt as the contract expects. */
export function toRolloutRequest(dates: RolloutDates): RolloutRequest {
  return {
    activations: (Object.entries(dates) as [Country, string | null][]).map(([country, date]) =>
      date ? { country, activatesAt: `${date}T00:00:00Z` } : { country },
    ),
  };
}

export function isoDay(now: Date): string {
  return now.toISOString().slice(0, 10);
}
