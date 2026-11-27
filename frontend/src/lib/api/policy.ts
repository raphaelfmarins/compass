import "server-only";
import { apiFetch, apiJson } from "./client";
import type { ChangeList, Country, PolicyFile, PolicyOverview, RolloutRequest, Rule, Topic } from "./types";

const BASE = "/admin/policy";

export const getPolicy = () => apiJson<PolicyOverview>(BASE);

export const listTopics = (versionId: string, country: Country) =>
  apiJson<Topic[]>(`${BASE}/versions/${versionId}/topics?${new URLSearchParams({ country })}`);

export function listRules(versionId: string, country: Country, filter: { topic?: string; fileId?: string } = {}) {
  const query = new URLSearchParams({ country });
  if (filter.topic) query.set("topic", filter.topic);
  if (filter.fileId) query.set("fileId", filter.fileId);
  return apiJson<Rule[]>(`${BASE}/versions/${versionId}/rules?${query}`);
}

export const listFiles = (versionId: string) => apiJson<PolicyFile[]>(`${BASE}/versions/${versionId}/files`);

export const listChanges = (versionId: string, country: Country) =>
  apiJson<ChangeList>(`${BASE}/versions/${versionId}/changes?${new URLSearchParams({ country })}`);

export const downloadFile = (fileId: string) =>
  apiFetch(`${BASE}/files/${fileId}/download`, { redirect: "manual" });

export async function publishDraft(request: RolloutRequest) {
  await apiFetch(`${BASE}/draft/publish`, { method: "POST", body: JSON.stringify(request) });
}

export async function restoreVersion(versionId: string, request: RolloutRequest) {
  await apiFetch(`${BASE}/versions/${versionId}/restore`, { method: "POST", body: JSON.stringify(request) });
}

export async function discardDraft() {
  await apiFetch(`${BASE}/draft`, { method: "DELETE" });
}

export async function uploadFiles(form: FormData) {
  await apiFetch(`${BASE}/draft/files`, { method: "POST", body: form });
}

export async function replaceFile(fileId: string, form: FormData) {
  await apiFetch(`${BASE}/draft/files/${fileId}`, { method: "PUT", body: form });
}

export async function removeFile(fileId: string) {
  await apiFetch(`${BASE}/draft/files/${fileId}`, { method: "DELETE" });
}
