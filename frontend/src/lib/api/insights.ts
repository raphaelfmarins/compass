import "server-only";
import { cache } from "react";
import { apiJson } from "./client";
import type { Country, Insights, InsightsPeriod, Language } from "./types";

/** With `language`, gap texts come in the admin's language (English when a topic has none in it). */
export const getInsights = cache((country: Country | undefined, period: InsightsPeriod, language?: Language) => {
  const query = new URLSearchParams({ period });
  if (country) query.set("country", country);
  if (language) query.set("language", language);
  return apiJson<Insights>(`/admin/insights?${query}`);
});
