import { createHmac } from "node:crypto";
import type { CognitoConfig } from "./config";
import type { TokenSet } from "./session-cookies";

type AuthenticationResult = { AccessToken?: string; ExpiresIn?: number; RefreshToken?: string };

const nowSeconds = () => Math.floor(Date.now() / 1000);

type CognitoError = { __type?: string; message?: string };

/** Calls a public (unsigned) Cognito user pool API. */
async function requestCognito(
  config: CognitoConfig,
  operation: "InitiateAuth" | "GetTokensFromRefreshToken" | "RevokeToken",
  body: object,
  fetchFn: typeof fetch,
): Promise<{ ok: boolean; json: Record<string, unknown> }> {
  const response = await fetchFn(`${new URL(config.issuer).origin}/`, {
    method: "POST",
    headers: {
      "Content-Type": "application/x-amz-json-1.1",
      "X-Amz-Target": `AWSCognitoIdentityProviderService.${operation}`,
    },
    body: JSON.stringify(body),
  });
  return { ok: response.ok, json: ((await response.json().catch(() => ({}))) ?? {}) as Record<string, unknown> };
}

/** Null on any error response. */
async function callCognito(...args: Parameters<typeof requestCognito>): Promise<Record<string, unknown> | null> {
  const { ok, json } = await requestCognito(...args);
  return ok ? json : null;
}

/** Message the pre-token-generation Lambda throws for a user whose Compass access was revoked (see README). */
export const ACCESS_REVOKED_MARKER = "ACCESS_REVOKED";

/**
 * A user whose access was taken away, as opposed to a session that simply ended: the pre-token Lambda denied
 * the user, or the user is disabled. A revoked refresh token alone is not enough: a rotated token replayed by a
 * second tab looks the same, and must not lock the user out.
 */
export function isAccessRevoked(error: CognitoError): boolean {
  const message = error.message ?? "";
  if (error.__type === "UserLambdaValidationException") return message.includes(ACCESS_REVOKED_MARKER);
  return error.__type === "NotAuthorizedException" && /disabled/i.test(message);
}

export type RefreshResult = { tokens: TokenSet } | { error: "expired" | "revoked" };

function toTokenSet(result: AuthenticationResult | undefined, now: number): TokenSet | null {
  if (!result?.AccessToken || !result.ExpiresIn) return null;
  return {
    accessToken: result.AccessToken,
    expiresAt: now + result.ExpiresIn,
    ...(result.RefreshToken ? { refreshToken: result.RefreshToken } : {}),
  };
}

const clientSecret = (config: CognitoConfig) => (config.clientSecret ? { ClientSecret: config.clientSecret } : {});

/** Required by InitiateAuth when the app client has a secret. */
export function secretHash(username: string, clientId: string, secret: string): string {
  return createHmac("sha256", secret).update(username + clientId).digest("base64");
}

/**
 * Password sign-in for Cognito-native users (the demo accounts); USER_PASSWORD_AUTH must be enabled
 * on the app client. Null when Cognito rejects the credentials or asks for a challenge.
 */
export async function signInWithPassword(
  config: CognitoConfig,
  email: string,
  password: string,
  fetchFn: typeof fetch = fetch,
  now = nowSeconds(),
): Promise<TokenSet | null> {
  const response = await callCognito(
    config,
    "InitiateAuth",
    {
      AuthFlow: "USER_PASSWORD_AUTH",
      ClientId: config.clientId,
      AuthParameters: {
        USERNAME: email,
        PASSWORD: password,
        ...(config.clientSecret ? { SECRET_HASH: secretHash(email, config.clientId, config.clientSecret) } : {}),
      },
    },
    fetchFn,
  );
  return toTokenSet(response?.AuthenticationResult as AuthenticationResult | undefined, now);
}

/**
 * New tokens from a refresh token. With rotation enabled on the app client Cognito returns a new refresh
 * token and invalidates the old one after the grace period, so a replayed token is rejected.
 */
export async function refreshTokens(
  config: CognitoConfig,
  refreshToken: string,
  fetchFn: typeof fetch = fetch,
  now = nowSeconds(),
): Promise<RefreshResult> {
  const { ok, json } = await requestCognito(
    config,
    "GetTokensFromRefreshToken",
    { RefreshToken: refreshToken, ClientId: config.clientId, ...clientSecret(config) },
    fetchFn,
  );
  if (!ok) return { error: isAccessRevoked(json as CognitoError) ? "revoked" : "expired" };
  const tokens = toTokenSet(json.AuthenticationResult as AuthenticationResult | undefined, now);
  return tokens ? { tokens } : { error: "expired" };
}

/** Revokes the refresh token and the access tokens issued from it. */
export async function revokeToken(config: CognitoConfig, refreshToken: string, fetchFn: typeof fetch = fetch): Promise<boolean> {
  const response = await callCognito(
    config,
    "RevokeToken",
    { Token: refreshToken, ClientId: config.clientId, ...clientSecret(config) },
    fetchFn,
  );
  return response !== null;
}

/** Ends the Cognito (and federated) browser session; `logoutUri` must be registered on the app client. */
export function logoutUrl(config: CognitoConfig, logoutUri: string): string {
  return `${config.domain}/logout?${new URLSearchParams({ client_id: config.clientId, logout_uri: logoutUri })}`;
}
