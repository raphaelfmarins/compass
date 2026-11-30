"use server";

import { toActionResult } from "@/lib/action-result";
import * as api from "@/lib/api/settings";
import { revalidateScreens } from "@/lib/revalidate";

/** Runs a mutation, then re-renders with fresh settings data. */
async function mutate(run: () => Promise<unknown>) {
  const result = await toActionResult(run);
  revalidateScreens();
  return result;
}

export async function enableManagerGroups(emails: string[]) {
  return mutate(() => Promise.all(emails.map((email) => api.enableManagerGroup(email))));
}

export async function disableManagerGroup(email: string) {
  return mutate(() => api.disableManagerGroup(email));
}

export async function searchAvailableGroups(q: string) {
  return api.searchAvailableGroups(q);
}
