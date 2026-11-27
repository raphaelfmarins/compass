const COMPANY_CLAIM = "custom:company_id";
const UNKNOWN_COMPANY = "unknown";

/**
 * Company id from the access token, used only to scope cache tags. The token is not verified here:
 * the API verifies it, and cached responses are keyed by the token itself, never by this value.
 */
export function companyOf(token: string): string {
  try {
    const payload = JSON.parse(Buffer.from(token.split(".")[1] ?? "", "base64url").toString("utf8"));
    const company = payload?.[COMPANY_CLAIM];
    return typeof company === "string" && company ? company : UNKNOWN_COMPANY;
  } catch {
    return UNKNOWN_COMPANY;
  }
}
