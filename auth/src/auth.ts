import { betterAuth, type BetterAuthPlugin } from "better-auth";
import { createAuthEndpoint } from "better-auth/api";
import { getAccountCookie, parseCookies } from "better-auth/cookies";
import { nextCookies } from "better-auth/next-js";
import { z } from "zod";
import type { Config } from "@/lib/config";
import { getConfig } from "@/lib/config";
import { resolveReturnTo, signInPath } from "@/lib/return-to";
import { isBetterAuthCookie, sessionCookies, type TokenSet } from "@/lib/session-cookies";

type AccountData = { accessToken?: string | null; accessTokenExpiresAt?: string | Date | null; refreshToken?: string | null };

function tokenSetFrom(account: AccountData | null): TokenSet | null {
  if (!account?.accessToken || !account.accessTokenExpiresAt) return null;
  return {
    accessToken: account.accessToken,
    expiresAt: Math.floor(new Date(account.accessTokenExpiresAt).getTime() / 1000),
    refreshToken: account.refreshToken ?? undefined,
  };
}

/**
 * After the Cognito callback Better Auth holds the tokens in its (encrypted, short-lived) account cookie.
 * This endpoint moves them into the Compass cookies, drops Better Auth's cookies and returns to the product.
 */
const handoff = (config: Config) =>
  ({
    id: "compass-handoff",
    endpoints: {
      handoff: createAuthEndpoint(
        "/handoff",
        { method: "GET", query: z.object({ returnTo: z.string().optional() }) },
        async (ctx) => {
          const returnTo = resolveReturnTo(ctx.query.returnTo, config.allowedOrigins);
          const tokens = tokenSetFrom(await getAccountCookie(ctx));
          for (const name of parseCookies(ctx.headers?.get("cookie") ?? "").keys()) {
            if (isBetterAuthCookie(name)) ctx.setCookie(name, "", { path: "/", maxAge: 0, secure: true, httpOnly: true });
          }
          if (!tokens) throw ctx.redirect(new URL(signInPath(returnTo) + "&error=1", config.publicUrl).href);
          for (const cookie of await sessionCookies(config, tokens)) ctx.setCookie(cookie.name, cookie.value, cookie.options);
          throw ctx.redirect(returnTo);
        },
      ),
    },
  }) satisfies BetterAuthPlugin;

function createAuth(config: Config) {
  return betterAuth({
    baseURL: config.publicUrl,
    basePath: "/api/auth",
    secret: config.secret,
    trustedOrigins: config.allowedOrigins,
    telemetry: { enabled: false },
    socialProviders:
      config.mode === "cognito"
        ? {
            cognito: {
              clientId: config.cognito.clientId,
              clientSecret: config.cognito.clientSecret,
              domain: config.cognito.domain,
              region: config.cognito.region,
              userPoolId: config.cognito.userPoolId,
            },
          }
        : {},
    onAPIError: { errorURL: `${config.publicUrl}/sign-in?error=1` },
    // Levels and messages only, never the extra arguments (they can hold tokens or profiles).
    logger: { level: "warn", log: (level, message) => console[level === "error" ? "error" : "warn"](`[auth] ${message}`) },
    plugins: [handoff(config), nextCookies()],
  });
}

let instance: ReturnType<typeof createAuth> | undefined;

/** Created lazily: configuration is read at request time, not during `next build`. */
export function getAuth() {
  instance ??= createAuth(getConfig());
  return instance;
}
