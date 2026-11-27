import { NextResponse, type NextRequest } from "next/server";
import { publicUrl, RETURN_TO_HEADER } from "@/lib/sign-in-url";

/** Passes the public page URL to Server Components so a sign-in redirect can bring the user back. */
export function proxy(request: NextRequest) {
  const headers = new Headers(request.headers);
  headers.set(RETURN_TO_HEADER, publicUrl(request.url, request.headers));
  return NextResponse.next({ request: { headers } });
}

export const config = { matcher: "/admin/:path*" };
