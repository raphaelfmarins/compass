"use server";

import { redirect } from "next/navigation";
import { savePreferences, setLanguage } from "@/app/[locale]/(manager)/actions";
import type { ActionResult } from "@/lib/action-result";
import { getMe } from "@/lib/api/manager";
import type { Language, Location } from "@/lib/api/types";
import { getAccessToken } from "@/lib/auth";
import { ADMIN_HOME, rolesOf } from "@/lib/token";

/**
 * Applies the admin's language (cookie) and returns to Policy. An admin who is also an onboarded manager gets it on
 * the manager profile too, so the Manager app does not switch it back from the profile.
 */
export async function saveAdminLanguage(language: Language): Promise<ActionResult> {
  const location = await managerLocation();
  if (location) {
    const result = await savePreferences({ language, location });
    if (result.error) return result;
  } else {
    await setLanguage(language);
  }
  redirect(ADMIN_HOME);
}

async function managerLocation(): Promise<Location | undefined> {
  if (!rolesOf(await getAccessToken()).includes("MANAGER")) return undefined;
  return (await getMe()).location;
}
