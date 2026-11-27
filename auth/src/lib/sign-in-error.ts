import { ACCESS_REVOKED_MARKER } from "./cognito";

export type SignInError = "access_revoked" | "failed";

/**
 * The sign-in page's message from its query: `access_revoked` from a refresh, or the OAuth error Better Auth
 * forwards when Cognito denied the sign-in (pre-token Lambda marker, or a disabled user).
 */
export function signInError(error: unknown, description: unknown): SignInError | undefined {
  if (!error) return undefined;
  const text = typeof description === "string" ? description : "";
  const revoked = error === "access_revoked" || text.includes(ACCESS_REVOKED_MARKER) || /disabled/i.test(text);
  return revoked ? "access_revoked" : "failed";
}
