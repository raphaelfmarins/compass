import { createHmac } from "node:crypto";
import type { AccessToken } from "./access-cookie";
import type { CognitoConfig } from "./config";

type InitiateAuthResponse = { AuthenticationResult?: { AccessToken?: string; ExpiresIn?: number } };

/** Required by Cognito when the app client has a secret. */
export function secretHash(username: string, clientId: string, clientSecret: string): string {
  return createHmac("sha256", clientSecret).update(username + clientId).digest("base64");
}

/**
 * Password sign-in for Cognito-native users (the demo accounts) through the public InitiateAuth API
 * (USER_PASSWORD_AUTH must be enabled on the app client). Returns null when Cognito rejects the credentials.
 */
export async function signInWithPassword(
  config: CognitoConfig,
  email: string,
  password: string,
  fetchFn: typeof fetch = fetch,
  now = Math.floor(Date.now() / 1000),
): Promise<AccessToken | null> {
  const response = await fetchFn(`${new URL(config.issuer).origin}/`, {
    method: "POST",
    headers: {
      "Content-Type": "application/x-amz-json-1.1",
      "X-Amz-Target": "AWSCognitoIdentityProviderService.InitiateAuth",
    },
    body: JSON.stringify({
      AuthFlow: "USER_PASSWORD_AUTH",
      ClientId: config.clientId,
      AuthParameters: {
        USERNAME: email,
        PASSWORD: password,
        ...(config.clientSecret ? { SECRET_HASH: secretHash(email, config.clientId, config.clientSecret) } : {}),
      },
    }),
  });
  if (!response.ok) return null;
  const result = ((await response.json()) as InitiateAuthResponse).AuthenticationResult;
  if (!result?.AccessToken || !result.ExpiresIn) return null;
  return { value: result.AccessToken, expiresAt: now + result.ExpiresIn };
}

/** Ends the Cognito (and federated) session; `logoutUri` must be a sign-out URL registered on the app client. */
export function logoutUrl(config: CognitoConfig, logoutUri: string): string {
  return `${config.domain}/logout?${new URLSearchParams({ client_id: config.clientId, logout_uri: logoutUri })}`;
}
