import type { NextRequest } from "next/server";
import { getAuth } from "@/auth";

/**
 * Only the OAuth callback and the handoff are public. Sign-in starts server-side (Server Action), and the
 * rest of Better Auth's endpoints (sessions, accounts, tokens) are not exposed.
 */
const PUBLIC_PATHS = new Set(["/api/auth/callback/cognito", "/api/auth/handoff"]);

export function GET(request: NextRequest) {
  if (!PUBLIC_PATHS.has(request.nextUrl.pathname)) return new Response(null, { status: 404 });
  return getAuth().handler(request);
}
