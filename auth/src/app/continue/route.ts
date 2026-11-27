import { NextResponse, type NextRequest } from "next/server";
import { auth } from "@/auth";
import { accessTokenCookie, isUsable } from "@/lib/access-cookie";
import { getConfig } from "@/lib/config";
import { resolveReturnTo, signInPath } from "@/lib/return-to";

/** Hands the signed-in user's access token to the product apps through the shared cookie, then goes back. */
export async function GET(request: NextRequest) {
  const config = getConfig();
  const returnTo = resolveReturnTo(request.nextUrl.searchParams.get("returnTo"), config.allowedOrigins);
  const session = await auth();
  const token = { value: session?.accessToken, expiresAt: session?.expiresAt };
  if (!isUsable(token)) return NextResponse.redirect(new URL(signInPath(returnTo), config.publicUrl), 303);

  const response = NextResponse.redirect(returnTo, 303);
  const cookie = accessTokenCookie(config, token);
  response.cookies.set(cookie.name, cookie.value, cookie.options);
  return response;
}
