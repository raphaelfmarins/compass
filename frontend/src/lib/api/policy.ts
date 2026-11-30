import "server-only";
import { cacheLife, cacheTag } from "next/cache";
import { cache } from "react";
import { cacheLifeUntil, nextActivation } from "@/lib/cache-life";
import { apiCachedJson, apiFetch, send, withCompanyCache } from "./client";
import type {
  ChangeList,
  Country,
  Language,
  PolicyFile,
  PolicyOverview,
  PreviewLocation,
  PublishRequest,
  RolloutRequest,
  Rule,
  RuleTopic,
  SourceDocument,
  Topic,
  UploadResult,
} from "./types";

const BASE = "/admin/policy";

/**
 * Reads are cached per company (tag) and deduplicated per request (React cache). A version goes live in a country
 * when its activation date passes, with no event, so no policy read is cached beyond the next activation.
 */
export const getPolicy = cache(() => withCompanyCache("policy", cachedOverview));

async function cachedOverview(token: string, tag: string): Promise<PolicyOverview> {
  "use cache";
  cacheTag(tag);
  const overview = (await (await send(token, BASE)).json()) as PolicyOverview;
  cacheLife(cacheLifeUntil(nextActivation(overview), Date.now()));
  return overview;
}

async function read<T>(path: string, pendingFlag?: string): Promise<T> {
  return apiCachedJson<T>(path, "policy", nextActivation(await getPolicy()), pendingFlag);
}

/** The query of a list in one country, or in every country (each rule once) when there is none. */
function inCountry(country?: Country, params: Record<string, string | undefined> = {}): string {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries({ country, ...params })) if (value) query.set(key, value);
  return query.size ? `?${query}` : "";
}

export const listTopics = cache((versionId: string, country?: Country) =>
  read<Topic[]>(`${BASE}/versions/${versionId}/topics${inCountry(country)}`),
);

/**
 * With `language`, rules written in another language come with a translation into it. A list with translations
 * still being produced is cached briefly, so a later load shows them.
 */
export const listRules = cache((versionId: string, country?: Country, topic?: RuleTopic, fileId?: string, language?: Language) =>
  read<Rule[]>(`${BASE}/versions/${versionId}/rules${inCountry(country, { topic, fileId, language })}`, "translationPending"),
);

export const listFiles = cache((versionId: string) => read<PolicyFile[]>(`${BASE}/versions/${versionId}/files`));

export const listChanges = cache((versionId: string, country?: Country) =>
  read<ChangeList>(`${BASE}/versions/${versionId}/changes${inCountry(country)}`),
);

export const listPreviewLocations = cache((versionId: string) =>
  read<PreviewLocation[]>(`${BASE}/versions/${versionId}/preview-locations`),
);

/** A file as a preview's source chip opens it; the translation is in the admin's language. */
export const getAdminSource = cache((fileId: string, language: Language, section?: string, translate?: boolean) => {
  const query = new URLSearchParams({ language });
  if (section) query.set("section", section);
  if (translate) query.set("translate", "true");
  return read<SourceDocument>(`${BASE}/files/${fileId}/source?${query}`);
});

export const downloadFile =(fileId: string) => apiFetch(`${BASE}/files/${fileId}/download`, { redirect: "manual" });

export async function publishDraft(request: PublishRequest) {
  await apiFetch(`${BASE}/draft/publish`, { method: "POST", body: JSON.stringify(request) });
}

export async function restoreVersion(versionId: string, request: RolloutRequest) {
  await apiFetch(`${BASE}/versions/${versionId}/restore`, { method: "POST", body: JSON.stringify(request) });
}

export async function discardDraft() {
  await apiFetch(`${BASE}/draft`, { method: "DELETE" });
}

export async function uploadFiles(form: FormData): Promise<UploadResult> {
  return (await apiFetch(`${BASE}/draft/files`, { method: "POST", body: form })).json() as Promise<UploadResult>;
}

export async function replaceFile(fileId: string, form: FormData) {
  await apiFetch(`${BASE}/draft/files/${fileId}`, { method: "PUT", body: form });
}

export async function removeFile(fileId: string) {
  await apiFetch(`${BASE}/draft/files/${fileId}`, { method: "DELETE" });
}
