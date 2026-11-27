"use server";

import { revalidatePath } from "next/cache";
import { toActionResult } from "@/lib/action-result";
import * as api from "@/lib/api/policy";
import { COUNTRIES, type Rule } from "@/lib/api/types";
import { POLICY_PATH } from "@/lib/policy-url";
import { toRolloutRequest, type RolloutDates } from "@/lib/rollout";

async function mutate(run: () => Promise<unknown>) {
  const result = await toActionResult(run);
  revalidatePath(POLICY_PATH);
  return result;
}

export async function publishDraft(dates: RolloutDates) {
  return mutate(() => api.publishDraft(toRolloutRequest(dates)));
}

export async function restoreVersion(versionId: string, dates: RolloutDates) {
  return mutate(() => api.restoreVersion(versionId, toRolloutRequest(dates)));
}

export async function discardDraft() {
  return mutate(() => api.discardDraft());
}

export async function uploadFiles(form: FormData) {
  return mutate(() => api.uploadFiles(form));
}

export async function replaceFile(fileId: string, form: FormData) {
  return mutate(() => api.replaceFile(fileId, form));
}

export async function removeFile(fileId: string) {
  return mutate(() => api.removeFile(fileId));
}

/** The contract has no file filter on rules, so rules of every country are fetched and matched by source file. */
export async function listFileRules(versionId: string, fileId: string): Promise<Rule[]> {
  const perCountry = await Promise.all(COUNTRIES.map((country) => api.listRules(versionId, country)));
  return perCountry.flat().filter((rule) => rule.source.fileId === fileId);
}
