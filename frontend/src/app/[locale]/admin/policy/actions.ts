"use server";

import { toActionResult, type ActionResult } from "@/lib/action-result";
import { ApiError } from "@/lib/api/client";
import * as api from "@/lib/api/policy";
import type { Country, GapFix, RejectedFile, RejectionProblem, RejectionReason, Rule } from "@/lib/api/types";
import { isLocale } from "@/lib/locale";
import { revalidateScreens } from "@/lib/revalidate";
import { toRolloutRequest, type RolloutDates } from "@/lib/rollout";

/** Runs a mutation, then re-renders with fresh policy data. */
async function mutate(run: () => Promise<unknown>) {
  const result = await toActionResult(run);
  await refreshPolicy();
  return result;
}

/** Re-reads the policy from the API; used while draft files are processed outside this app. */
export async function refreshPolicy() {
  revalidateScreens();
}

/** With a coverage gap, the fix is applied and the draft published in one call. */
export async function publishDraft(dates: RolloutDates, gapFix?: GapFix) {
  return mutate(() => api.publishDraft({ ...toRolloutRequest(dates), gapFix }));
}

/** `replacing` is the draft the Admin agreed to discard; the new draft's id lets the caller open it. */
export async function restoreVersion(versionId: string, replacing?: string): Promise<ActionResult & { draftId?: string }> {
  let draftId: string | undefined;
  const result = await mutate(async () => {
    draftId = (await api.restoreVersion(versionId, replacing)).id;
  });
  return { ...result, draftId };
}

export async function discardDraft() {
  return mutate(() => api.discardDraft());
}

/** Rejected files are not stored; they come back so the drawer can say why. Accepted ids let a caller follow a file. */
export async function uploadFiles(form: FormData): Promise<ActionResult & { accepted: string[]; rejected: RejectedFile[] }> {
  let accepted: string[] = [];
  let rejected: RejectedFile[] = [];
  const result = await mutate(async () => {
    const upload = await api.uploadFiles(form);
    accepted = upload.accepted.map((file) => file.id);
    rejected = upload.rejected;
  });
  return { ...result, accepted, rejected };
}

/** A rejected replacement leaves the draft unchanged and reports the reason. */
export async function replaceFile(fileId: string, form: FormData): Promise<ActionResult & { rejected?: RejectionReason }> {
  let rejected: RejectionReason | undefined;
  const result = await mutate(async () => {
    try {
      await api.replaceFile(fileId, form);
    } catch (error) {
      if (!(error instanceof ApiError) || error.problem?.code !== "FILE_REJECTED") throw error;
      rejected = (error.problem as RejectionProblem | undefined)?.reason;
    }
  });
  return { ...result, rejected };
}

export async function removeFile(fileId: string) {
  return mutate(() => api.removeFile(fileId));
}

/**
 * The file's rules in a country, or in every country when there is none; each rule once, in the Admin's [locale]
 * (passed by the caller: a Server Action cannot read the locale root segment).
 */
export async function listFileRules(versionId: string, fileId: string, country: Country | undefined, locale: string): Promise<Rule[]> {
  return api.listRules(versionId, country, undefined, fileId, isLocale(locale) ? locale : undefined);
}
