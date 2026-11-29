const UNKNOWN = "unknown";

/** Unverified JWT payload; the API verifies tokens. Undefined when the token is not a JWT. */
function payloadOf(token: string): Record<string, unknown> | undefined {
  try {
    const payload = JSON.parse(Buffer.from(token.split(".")[1] ?? "", "base64url").toString("utf8"));
    return payload && typeof payload === "object" ? payload : undefined;
  } catch {
    return undefined;
  }
}

function textClaim(token: string, claim: string): string | undefined {
  const value = payloadOf(token)?.[claim];
  return typeof value === "string" && value ? value : undefined;
}

/**
 * Company id from the access token, used only to scope cache tags. Cached responses are keyed by the token itself,
 * never by this value.
 */
export function companyOf(token: string): string {
  return textClaim(token, "custom:company_id") ?? UNKNOWN;
}

/** User id from the access token, used only to scope a manager's cache tags (cache keys are the token itself). */
export function subjectOf(token: string): string {
  return textClaim(token, "sub") ?? UNKNOWN;
}

export type Account = { name?: string; email?: string };

/** Name and email of the signed-in user, shown in the account menu. Only these values reach the browser. */
export function accountOf(token: string): Account {
  const name = textClaim(token, "name");
  const email = textClaim(token, "email");
  return { ...(name && { name }), ...(email && { email }) };
}

/** Expiry of the access token in epoch seconds (`exp`), used only to schedule the session refresh. */
export function expiryOf(token: string): number | undefined {
  const exp = payloadOf(token)?.exp;
  return typeof exp === "number" ? exp : undefined;
}

export type Role = "ADMIN" | "MANAGER";
const ROLES: Role[] = ["ADMIN", "MANAGER"];

/** Roles from the Cognito groups claim. Only routes the UI; the API enforces them. */
export function rolesOf(token: string): Role[] {
  const groups = payloadOf(token)?.["cognito:groups"];
  return Array.isArray(groups) ? ROLES.filter((role) => groups.includes(role)) : [];
}

/** Managers land on the Manager app (also when they are admins too); admins who are not managers on /admin. */
export const MANAGER_HOME = "/";
export const ADMIN_HOME = "/admin/policy";
export const ADMIN_PREFERENCES_PATH = "/admin/preferences";
