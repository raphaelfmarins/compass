import "server-only";
import { cache } from "react";
import { apiFetch, apiJson } from "./client";
import type {
  ChangeList,
  Country,
  Language,
  PolicyFile,
  PolicyOverview,
  PolicyVersion,
  PreviewLocation,
  PublishRequest,
  Rule,
  RuleTopic,
  SourceDocument,
  Topic,
  UploadResult,
} from "./types";

const BASE = "/admin/policy";

/** Reads go to the API on every request, deduplicated within it (React cache). */
export const getPolicy = cache(() => apiJson<PolicyOverview>(BASE));

/** The query of a list in one country, or in every country (each rule once) when there is none. */
function inCountry(country?: Country, params: Record<string, string | undefined> = {}): string {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries({ country, ...params })) if (value) query.set(key, value);
  return query.size ? `?${query}` : "";
}

export const listTopics = cache((versionId: string, country?: Country) =>
  apiJson<Topic[]>(`${BASE}/versions/${versionId}/topics${inCountry(country)}`),
);

/** With `language`, rules written in another language come with their stored translation into it. */
export const listRules = cache((versionId: string, country?: Country, topic?: RuleTopic, fileId?: string, language?: Language) =>
  apiJson<Rule[]>(`${BASE}/versions/${versionId}/rules${inCountry(country, { topic, fileId, language })}`),
);

export const listFiles = cache((versionId: string) => apiJson<PolicyFile[]>(`${BASE}/versions/${versionId}/files`));

/** With `language`, the rules of each change written in another language come with their stored translation into it. */
export const listChanges = cache((versionId: string, country?: Country, language?: Language) =>
  apiJson<ChangeList>(`${BASE}/versions/${versionId}/changes${inCountry(country, { language })}`),
);

export const listPreviewLocations = cache((versionId: string) =>
  apiJson<PreviewLocation[]>(`${BASE}/versions/${versionId}/preview-locations`),
);

/** A file as a preview's source chip opens it; the translation is in the admin's language. */
export const getAdminSource = cache((fileId: string, language: Language, section?: string, translate?: boolean) => {
  const query = new URLSearchParams({ language });
  if (section) query.set("section", section);
  if (translate) query.set("translate", "true");
  return apiJson<SourceDocument>(`${BASE}/files/${fileId}/source?${query}`);
});

export const downloadFile =(fileId: string) => apiFetch(`${BASE}/files/${fileId}/download`, { redirect: "manual" });

export async function publishDraft(request: PublishRequest) {
  await apiFetch(`${BASE}/draft/publish`, { method: "POST", body: JSON.stringify(request) });
}

/** Replaces the draft the Admin saw (`replacing`, none when absent) with a copy of a previous version; returns the new draft. */
export async function restoreVersion(versionId: string, replacing?: string) {
  const query = replacing ? `?${new URLSearchParams({ replacing })}` : "";
  return apiJson<PolicyVersion>(`${BASE}/versions/${versionId}/restore${query}`, { method: "POST" });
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
