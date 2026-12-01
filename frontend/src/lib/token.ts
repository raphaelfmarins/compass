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

/**
 * Managers land on the Manager app and admins on /admin. A user with both roles lands on /admin unless they chose the
 * Manager app in this browser session (see landingRedirect, applied by the proxy before any HTML is sent).
 */
export const MANAGER_HOME = "/";
export const ADMIN_HOME = "/admin/policy";
export const ADMIN_PREFERENCES_PATH = "/admin/preferences";
