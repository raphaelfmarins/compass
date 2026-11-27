import { NextResponse, type NextRequest } from "next/server";
import { getConfig } from "@/lib/config";
import { contentSecurityPolicy, GOOGLE_ACCOUNTS_ORIGIN } from "@/lib/csp";

/** Per-request nonce CSP for pages (Next.js applies the nonce to its own scripts). */
export function proxy(request: NextRequest) {
  const config = getConfig();
  const csp = contentSecurityPolicy({
    nonce: Buffer.from(crypto.randomUUID()).toString("base64"),
    development: process.env.NODE_ENV === "development",
    // A no-JS form submit follows redirects to Cognito and Google, which form-action also governs.
    formActionOrigins: config.mode === "cognito" ? [config.cognito.domain, GOOGLE_ACCOUNTS_ORIGIN] : [],
  });
  const headers = new Headers(request.headers);
  headers.set("Content-Security-Policy", csp);
  const response = NextResponse.next({ request: { headers } });
  response.headers.set("Content-Security-Policy", csp);
  return response;
}

export const config = {
  matcher: [
    {
      source: "/((?!api|continue|signout|\\.well-known|_next/static|_next/image|favicon.ico).*)",
      missing: [
        { type: "header", key: "next-router-prefetch" },
        { type: "header", key: "purpose", value: "prefetch" },
      ],
    },
  ],
};
