import "server-only";
import { cache } from "react";
import { apiCachedJson } from "./client";
import type { Country, Insights, InsightsPeriod } from "./types";

/** Cached per company; nothing in the app changes it, so entries refresh on the default cache life. */
export const getInsights = cache((country: Country | undefined, period: InsightsPeriod) => {
  const query = new URLSearchParams({ period });
  if (country) query.set("country", country);
  return apiCachedJson<Insights>(`/admin/insights?${query}`, "insights");
});
