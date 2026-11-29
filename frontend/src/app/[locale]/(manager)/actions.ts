"use server";

import { updateTag } from "next/cache";
import { cookies } from "next/headers";
import { toActionResult } from "@/lib/action-result";
import { managerTag } from "@/lib/api/client";
import * as api from "@/lib/api/manager";
import type { Language, Preferences, Rating, Route } from "@/lib/api/types";
import { LOCALE_COOKIE } from "@/lib/locale";
import type { SituationAction } from "@/lib/situations";

const YEAR_SECONDS = 365 * 24 * 3600;

/** Runs a mutation, then expires the manager's cached data (profile, lists, conversations). */
async function mutate(run: () => Promise<unknown>) {
  const result = await toActionResult(run);
  await refreshManager();
  return result;
}

/** Re-reads the manager's data, e.g. after a streamed reply was saved by the API. */
export async function refreshManager() {
  updateTag(await managerTag());
}

/** The language cookie picks the locale shell for every later request (see proxy.ts). */
export async function setLanguage(language: Language) {
  (await cookies()).set(LOCALE_COOKIE, language, { path: "/", maxAge: YEAR_SECONDS, sameSite: "lax", secure: true, httpOnly: true });
}

export async function savePreferences(preferences: Preferences) {
  const result = await mutate(() => api.updatePreferences(preferences));
  if (!result.error) await setLanguage(preferences.language);
  return result;
}

export async function runSituationAction(action: SituationAction) {
  return mutate(() => {
    switch (action.type) {
      case "pin":
        return api.updateSituation(action.id, { pinned: action.pinned });
      case "rename":
        return api.updateSituation(action.id, { title: action.title });
      case "done":
        return api.markDone(action.id, action.outcome);
      case "reopen":
        return api.reopenSituation(action.id);
      case "delete":
        return api.deleteSituation(action.id);
    }
  });
}

export async function rateMessage(situationId: string, messageId: string, rating: Rating) {
  return mutate(() => api.rateMessage(situationId, messageId, rating));
}

export async function reportMessage(situationId: string, messageId: string) {
  return mutate(() => api.reportMessage(situationId, messageId));
}

export async function searchSituations(q: string) {
  return api.searchSituations(q);
}

/** "Load more" on All situations. */
export async function loadSituations(route: Route | undefined, cursor: string) {
  return api.listSituations(route, cursor);
}
