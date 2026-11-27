import { refreshTokens, revokeToken, type RefreshResult } from "./cognito";
import type { Config } from "./config";
import { refreshDevTokens, type DevTokenSettings } from "./dev-tokens";

export function devTokenSettings(config: Extract<Config, { mode: "dev" }>): DevTokenSettings {
  return {
    issuer: config.publicUrl,
    accessTokenTtlSeconds: config.accessTokenTtlSeconds,
    refreshTokenTtlSeconds: config.refreshTokenTtlSeconds,
  };
}

export type { RefreshResult };

/**
 * New tokens for a refresh token, `expired` when the session is over (expired, signed out, or a rotated token
 * replayed) or `revoked` when the user lost access. Without rotation Cognito returns no new refresh token, so
 * the current one is kept.
 */
export async function refreshSession(config: Config, refreshToken: string | null): Promise<RefreshResult> {
  if (!refreshToken) return { error: "expired" };
  const result =
    config.mode === "cognito"
      ? await refreshTokens(config.cognito, refreshToken)
      : await refreshDev(refreshToken, devTokenSettings(config));
  if ("error" in result) return result;
  return { tokens: { ...result.tokens, refreshToken: result.tokens.refreshToken ?? refreshToken } };
}

async function refreshDev(refreshToken: string, settings: DevTokenSettings): Promise<RefreshResult> {
  const tokens = await refreshDevTokens(refreshToken, settings);
  return tokens ? { tokens } : { error: "expired" };
}

/** Best effort: sign-out clears the cookies even when Cognito cannot be reached. Dev tokens just expire. */
export async function revokeSession(config: Config, refreshToken: string | null): Promise<void> {
  if (config.mode !== "cognito" || !refreshToken) return;
  try {
    await revokeToken(config.cognito, refreshToken);
  } catch {
    console.warn("[auth] refresh token revocation failed");
  }
}
