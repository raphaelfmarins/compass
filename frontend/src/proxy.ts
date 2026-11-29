import { NextResponse, type NextRequest } from "next/server";
import { LOCALE_COOKIE, localizedPath, resolveLocale } from "@/lib/locale";
import { publicUrl, RETURN_TO_HEADER } from "@/lib/sign-in-url";

/**
 * Serves every page from its hidden locale segment (the manager's language cookie) and passes the public page URL to
 * Server Components so a sign-in redirect can bring the user back.
 */
export function proxy(request: NextRequest) {
  const headers = new Headers(request.headers);
  headers.set(RETURN_TO_HEADER, publicUrl(request.url, request.headers));
  const url = request.nextUrl.clone();
  url.pathname = localizedPath(url.pathname, resolveLocale(request.cookies.get(LOCALE_COOKIE)?.value));
  return NextResponse.rewrite(url, { request: { headers } });
}

export const config = { matcher: "/((?!_next/|api/|health|favicon.ico).*)" };
