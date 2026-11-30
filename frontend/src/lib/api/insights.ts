import "server-only";
import { cache } from "react";
import { apiJson } from "./client";
import type { Country, Insights, InsightsPeriod } from "./types";

export const getInsights = cache((country: Country | undefined, period: InsightsPeriod) => {
  const query = new URLSearchParams({ period });
  if (country) query.set("country", country);
  return apiJson<Insights>(`/admin/insights?${query}`);
});
