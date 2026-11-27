import "server-only";
import { apiFetch, apiJson } from "./client";
import type { AvailableGroup, ManagerGroup, ManagerPage } from "./types";

const BASE = "/admin/settings";

export const listManagerGroups = () => apiJson<ManagerGroup[]>(`${BASE}/manager-groups`);

export async function enableManagerGroup(email: string) {
  await apiFetch(`${BASE}/manager-groups`, { method: "POST", body: JSON.stringify({ email }) });
}

export async function disableManagerGroup(email: string) {
  await apiFetch(`${BASE}/manager-groups/${encodeURIComponent(email)}`, { method: "DELETE" });
}

export const searchAvailableGroups = (q: string) =>
  apiJson<AvailableGroup[]>(`${BASE}/available-groups?${new URLSearchParams({ q })}`);

export const listManagers = (page: number, size: number) =>
  apiJson<ManagerPage>(`${BASE}/managers?${new URLSearchParams({ page: String(page), size: String(size) })}`);
