"use server";

import { updateTag } from "next/cache";
import { toActionResult } from "@/lib/action-result";
import { companyTag } from "@/lib/api/client";
import * as api from "@/lib/api/policy";
import type { Country, Rule } from "@/lib/api/types";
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

/** Rules require a country, so one call is made per country the file covers (usually one). */
export async function listFileRules(versionId: string, fileId: string, countries: Country[]): Promise<Rule[]> {
  const perCountry = await Promise.all(countries.map((country) => api.listRules(versionId, country, undefined, fileId)));
  return perCountry.flat();
}
