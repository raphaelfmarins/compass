"use server";

import { updateTag } from "next/cache";
import { toActionResult, type ActionResult } from "@/lib/action-result";
import { ApiError, companyTag } from "@/lib/api/client";
import * as api from "@/lib/api/policy";
import type { Country, GapFix, RejectedFile, RejectionProblem, RejectionReason, Rule } from "@/lib/api/types";
import { toRolloutRequest, type RolloutDates } from "@/lib/rollout";

/** Runs a mutation, then expires the company's cached policy data so every admin reads fresh data. */
async function mutate(run: () => Promise<unknown>) {
  const result = await toActionResult(run);
  await refreshPolicy();
  return result;
}

/** Re-reads the policy from the API; used while draft files are processed outside this app. */
export async function refreshPolicy() {
  updateTag(await companyTag("policy"));
}

/** With a coverage gap, the fix is applied and the draft published in one call. */
export async function publishDraft(dates: RolloutDates, gapFix?: GapFix) {
  return mutate(() => api.publishDraft({ ...toRolloutRequest(dates), gapFix }));
}

export async function restoreVersion(versionId: string, dates: RolloutDates) {
  return mutate(() => api.restoreVersion(versionId, toRolloutRequest(dates)));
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

/** Rules require a country, so one call is made per country the file covers (usually one). */
export async function listFileRules(versionId: string, fileId: string, countries: Country[]): Promise<Rule[]> {
  const perCountry = await Promise.all(countries.map((country) => api.listRules(versionId, country, undefined, fileId)));
  return perCountry.flat();
}
