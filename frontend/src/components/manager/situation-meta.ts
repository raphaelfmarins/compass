"use client";

import { useLocale, useTranslations } from "next-intl";
import type { SituationContext, SituationSummary } from "@/lib/api/types";
import { countryName } from "@/lib/format";
import { contextLine } from "@/lib/manager";

/** Context line of a situation in the current locale ("Marcos P. · Brazil · CLT"). */
export function useContextLine() {
  const locale = useLocale();
  return (context?: SituationContext) => contextLine(context, (code) => countryName(code, locale));
}

/** A list row's second line: who and where while open, how it ended once done. */
export function useSummaryMeta() {
  const t = useTranslations("manager.outcomes");
  const line = useContextLine();
  return (situation: SituationSummary) =>
    situation.status === "DONE" && situation.outcome ? t(situation.outcome) : line(situation.context);
}
