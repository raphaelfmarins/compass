import { NextResponse, type NextRequest } from "next/server";
import { getConfig, type Config } from "@/lib/config";
import { isAllowedOrigin, isCrossSiteRequest, resolveReturnTo, signInPath } from "@/lib/return-to";
import { refreshSession, type RefreshResult } from "@/lib/session";
import { decryptRefreshToken, REFRESH_COOKIE_NAME, sessionCookies } from "@/lib/session-cookies";

// Failed refreshes leave the cookies alone: another tab may have just rotated them.

async function refresh(request: NextRequest, config: Config): Promise<RefreshResult> {
  const refreshToken = await decryptRefreshToken(request.cookies.get(REFRESH_COOKIE_NAME)?.value, config.secret);
  return refreshSession(config, refreshToken);
}

async function withSessionCookies(response: NextResponse, config: Config, result: RefreshResult) {
  if ("tokens" in result) {
    for (const cookie of await sessionCookies(config, result.tokens)) response.cookies.set(cookie.name, cookie.value, cookie.options);
  }
  return response;
}

/**
 * Background refresh: `fetch(AUTH_URL/session/refresh, { method: "POST", credentials: "include" })` from an
 * allowed origin a few minutes before the access token expires (a simple CORS request, no preflight).
 * 200 `{ expiresAt }` with fresh cookies, 401 `session_expired`, 403 `access_revoked`.
 */
export async function POST(request: NextRequest) {
  const config = getConfig();
  const origin = request.headers.get("origin");
  if (!isAllowedOrigin(origin, config.allowedOrigins)) return new Response(null, { status: 403 });

  const result = await refresh(request, config);
  const body =
    "tokens" in result
      ? { status: 200, json: { expiresAt: result.tokens.expiresAt } }
      : result.error === "revoked"
        ? { status: 403, json: { error: "access_revoked" } }
        : { status: 401, json: { error: "session_expired" } };
  const response = NextResponse.json(body.json, {
    status: body.status,
    headers: {
      "Access-Control-Allow-Origin": origin!,
      "Access-Control-Allow-Credentials": "true",
      "Cache-Control": "no-store",
      Vary: "Origin",
    },
  });
  return withSessionCookies(response, config, result);
}

/**
 * Fallback and entry point: a top-level redirect from a product (`?returnTo=`) when the background refresh
 * failed or the access cookie is missing. Goes back with fresh cookies, or to the sign-in page.
 */
export async function GET(request: NextRequest) {
  if (isCrossSiteRequest(request.headers)) return new Response(null, { status: 403 });
  const config = getConfig();
  const returnTo = resolveReturnTo(request.nextUrl.searchParams.get("returnTo"), config.allowedOrigins);

  const result = await refresh(request, config);
  if ("tokens" in result) return withSessionCookies(NextResponse.redirect(returnTo, 303), config, result);

  const signIn = new URL(signInPath(returnTo), config.publicUrl);
  if (result.error === "revoked") signIn.searchParams.set("error", "access_revoked");
  return NextResponse.redirect(signIn, 303);
}
