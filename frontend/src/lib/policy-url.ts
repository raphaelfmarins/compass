import type { ChangeType, Country, RuleTopic } from "./api/types";
import type { PolicyView } from "./policy";

export const POLICY_PATH = "/admin/policy";

/** The "All" country tab of the rules and changes views; in the files view no country means all. */
export const ALL_COUNTRIES = "all";

export type PolicyParams = {
  v?: string;
  view?: PolicyView;
  country?: Country | typeof ALL_COUNTRIES;
  topic?: RuleTopic;
  type?: ChangeType;
};

/** 10e Preview: a version as a manager sees it. */
export const previewHref = (versionId: string) => `${POLICY_PATH}/preview?${new URLSearchParams({ v: versionId })}`;

/** Admin view of a cited policy file, opened from a Preview source chip. */
export const adminSourceHref = (fileId: string, section?: string) =>
  `${POLICY_PATH}/source?${new URLSearchParams({ file: fileId, ...(section && { section }) })}`;

/** Builds a policy URL from the current params and a patch; undefined values drop the param. */
export function policyHref(current: PolicyParams, patch: PolicyParams): string {
  const merged = { ...current, ...patch };
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(merged)) {
    if (value) query.set(key, value);
  }
  const qs = query.toString();
  return qs ? `${POLICY_PATH}?${qs}` : POLICY_PATH;
}
