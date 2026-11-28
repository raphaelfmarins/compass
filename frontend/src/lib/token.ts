const COMPANY_CLAIM = "custom:company_id";
const UNKNOWN_COMPANY = "unknown";

/** Unverified JWT payload; the API verifies tokens. Undefined when the token is not a JWT. */
function payloadOf(token: string): Record<string, unknown> | undefined {
  try {
    const payload = JSON.parse(Buffer.from(token.split(".")[1] ?? "", "base64url").toString("utf8"));
    return payload && typeof payload === "object" ? payload : undefined;
  } catch {
    return undefined;
  }
}

/**
 * Company id from the access token, used only to scope cache tags. Cached responses are keyed by the token itself,
 * never by this value.
 */
export function companyOf(token: string): string {
  const company = payloadOf(token)?.[COMPANY_CLAIM];
  return typeof company === "string" && company ? company : UNKNOWN_COMPANY;
}

export type Account = { name?: string; email?: string };

/** Name and email of the signed-in user, shown in the account menu. Only these values reach the browser. */
export function accountOf(token: string): Account {
  const payload = payloadOf(token);
  const text = (claim: string) => {
    const value = payload?.[claim];
    return typeof value === "string" && value ? value : undefined;
  };
  const name = text("name");
  const email = text("email");
  return { ...(name && { name }), ...(email && { email }) };
}

/** Expiry of the access token in epoch seconds (`exp`), used only to schedule the session refresh. */
export function expiryOf(token: string): number | undefined {
  const exp = payloadOf(token)?.exp;
  return typeof exp === "number" ? exp : undefined;
}
