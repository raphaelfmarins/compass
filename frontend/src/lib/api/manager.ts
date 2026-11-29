import "server-only";
import { cache } from "react";
import { apiFetch, apiJson, apiManagerCachedJson } from "./client";
import type {
  CountryLocations,
  Me,
  Outcome,
  Preferences,
  Rating,
  Route,
  SituationDetail,
  SituationPage,
  SituationSummary,
  SourceDocument,
} from "./types";

const query = (params: Record<string, string | undefined>) => {
  const search = new URLSearchParams(Object.entries(params).filter((entry): entry is [string, string] => !!entry[1]));
  return search.size ? `?${search}` : "";
};

export const getMe = cache(() => apiManagerCachedJson<Me>("/me"));

export const listLocations = cache(() => apiManagerCachedJson<CountryLocations[]>("/locations"));

export const updatePreferences = (preferences: Preferences) =>
  apiJson<Me>("/me/preferences", { method: "PUT", body: JSON.stringify(preferences) });

export const listSituations = cache((route?: Route, cursor?: string) =>
  apiManagerCachedJson<SituationPage>(`/situations${query({ route, cursor })}`),
);

/** Live search, not cached. */
export const searchSituations = (q: string) => apiJson<SituationSummary[]>(`/situations/search${query({ q })}`);

export const getSituation = cache((id: string) => apiManagerCachedJson<SituationDetail>(`/situations/${id}`));

export const updateSituation = (id: string, patch: { title?: string; pinned?: boolean }) =>
  apiFetch(`/situations/${id}`, { method: "PATCH", body: JSON.stringify(patch) });

export const deleteSituation = (id: string) => apiFetch(`/situations/${id}`, { method: "DELETE" });

export const markDone = (id: string, outcome: Outcome) =>
  apiFetch(`/situations/${id}/done`, { method: "POST", body: JSON.stringify({ outcome }) });

export const reopenSituation = (id: string) => apiFetch(`/situations/${id}/reopen`, { method: "POST" });

export const rateMessage = (id: string, messageId: string, rating: Rating) =>
  apiFetch(`/situations/${id}/messages/${messageId}/feedback`, { method: "PUT", body: JSON.stringify({ rating }) });

export const reportMessage = (id: string, messageId: string) =>
  apiFetch(`/situations/${id}/messages/${messageId}/report`, { method: "POST" });

export const getSource = cache((fileId: string, section?: string, translate?: boolean) =>
  apiManagerCachedJson<SourceDocument>(`/sources/${fileId}${query({ section, translate: translate ? "true" : undefined })}`),
);
