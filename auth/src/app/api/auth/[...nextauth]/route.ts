import type { NextRequest } from "next/server";
import { handlers } from "@/auth";

export const { POST } = handlers;

/** The session endpoint is not exposed: it would hand the access token to page scripts. */
export function GET(request: NextRequest) {
  if (request.nextUrl.pathname.endsWith("/session")) return new Response(null, { status: 404 });
  return handlers.GET(request);
}
