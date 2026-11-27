import { NextResponse, type NextRequest } from "next/server";
import { clearedAccessTokenCookie, isAuthJsCookie } from "@/lib/access-cookie";
import { logoutUrl } from "@/lib/cognito";
import { getConfig } from "@/lib/config";
import { isAllowedOrigin, resolveReturnTo, signInPath } from "@/lib/return-to";

/**
 * Product apps sign out with a form POST here (field `returnTo`). Only allowed origins may post (CSRF).
 * Clears the shared cookie and the Auth.js session, then ends the Cognito session when there is one.
 */
export async function POST(request: NextRequest) {
  const config = getConfig();
  if (!isAllowedOrigin(request.headers.get("origin"), [...config.allowedOrigins, config.publicUrl])) {
    return new Response(null, { status: 403 });
  }
  const form = await request.formData();
  const returnTo = resolveReturnTo(form.get("returnTo"), config.allowedOrigins);
  const target =
    config.mode === "cognito"
      ? logoutUrl(config.cognito, `${config.publicUrl}/`)
      : new URL(signInPath(returnTo), config.publicUrl);

  const response = NextResponse.redirect(target, 303);
  const cleared = clearedAccessTokenCookie(config);
  response.cookies.set(cleared.name, cleared.value, cleared.options);
  for (const { name } of request.cookies.getAll()) {
    if (isAuthJsCookie(name)) response.cookies.set(name, "", { path: "/", maxAge: 0, secure: true, httpOnly: true });
  }
  return response;
}
