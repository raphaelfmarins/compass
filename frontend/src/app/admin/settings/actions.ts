"use server";

import { updateTag } from "next/cache";
import { toActionResult } from "@/lib/action-result";
import { companyTag } from "@/lib/api/client";
import * as api from "@/lib/api/settings";

/** Runs a mutation, then expires the company's cached settings data. */
async function mutate(run: () => Promise<unknown>) {
  const result = await toActionResult(run);
  updateTag(await companyTag("settings"));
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
