import type { ChangeType, Country } from "./api/types";
import type { PolicyView } from "./policy";

export const POLICY_PATH = "/admin/policy";

export type PolicyParams = {
  v?: string;
  view?: PolicyView;
  country?: Country;
  topic?: string;
  type?: ChangeType;
};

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
