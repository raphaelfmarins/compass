"use server";

import { revalidatePath } from "next/cache";
import { toActionResult } from "@/lib/action-result";
import * as api from "@/lib/api/settings";

const SETTINGS_PATH = "/admin/settings";

export async function enableManagerGroups(emails: string[]) {
  const result = await toActionResult(() => Promise.all(emails.map((email) => api.enableManagerGroup(email))));
  revalidatePath(SETTINGS_PATH);
  return result;
}

export async function disableManagerGroup(email: string) {
  const result = await toActionResult(() => api.disableManagerGroup(email));
  revalidatePath(SETTINGS_PATH);
  return result;
}

export async function searchAvailableGroups(q: string) {
  return api.searchAvailableGroups(q);
}
