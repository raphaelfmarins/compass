import { NextResponse, type NextRequest } from "next/server";
import { logoutUrl } from "@/lib/cognito";
import { getConfig } from "@/lib/config";
import { isAllowedOrigin, resolveReturnTo, SIGN_IN_PATH, signInPath } from "@/lib/return-to";
import { revokeSession } from "@/lib/session";
import { clearedSessionCookies, decryptRefreshToken, REFRESH_COOKIE_NAME } from "@/lib/session-cookies";

/**
 * Products sign out with a form POST here (field `returnTo`); only allowed origins may post (CSRF).
 * Revokes the refresh token at Cognito, clears both cookies, then ends the Cognito browser session.
 */
export async function POST(request: NextRequest) {
  const config = getConfig();
  if (!isAllowedOrigin(request.headers.get("origin"), [...config.allowedOrigins, config.publicUrl])) {
    return new Response(null, { status: 403 });
  }
  const form = await request.formData();
  const returnTo = resolveReturnTo(form.get("returnTo"), config.allowedOrigins);
  await revokeSession(config, await decryptRefreshToken(request.cookies.get(REFRESH_COOKIE_NAME)?.value, config.secret));

  const target =
    config.mode === "cognito"
      ? logoutUrl(config.cognito, `${config.publicUrl}${SIGN_IN_PATH}`)
      : new URL(signInPath(returnTo), config.publicUrl);
  const response = NextResponse.redirect(target, 303);
  for (const cookie of clearedSessionCookies(config)) response.cookies.set(cookie.name, cookie.value, cookie.options);
  return response;
}
