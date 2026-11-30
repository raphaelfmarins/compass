import "server-only";
import { cache } from "react";
import { apiFetch, apiJson } from "./client";
import type { AvailableGroup, ManagerGroup, ManagerPage } from "./types";

const BASE = "/admin/settings";

export const listManagerGroups = cache(() => apiJson<ManagerGroup[]>(`${BASE}/manager-groups`));

export const listManagers = cache((page: number, size: number) =>
  apiJson<ManagerPage>(`${BASE}/managers?${new URLSearchParams({ page: String(page), size: String(size) })}`),
);

export async function enableManagerGroup(email: string) {
  await apiFetch(`${BASE}/manager-groups`, { method: "POST", body: JSON.stringify({ email }) });
}

export async function disableManagerGroup(email: string) {
  await apiFetch(`${BASE}/manager-groups/${encodeURIComponent(email)}`, { method: "DELETE" });
}

/** Live search, not cached. */
export const searchAvailableGroups = (q: string) =>
  apiJson<AvailableGroup[]>(`${BASE}/available-groups?${new URLSearchParams({ q })}`);
