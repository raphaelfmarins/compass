import { NextResponse, type NextRequest } from "next/server";
import { getConfig } from "@/lib/config";
import { refreshPath, resolveReturnTo } from "@/lib/return-to";

/** Products send users to `AUTH_URL/`: try a silent refresh first, which falls back to the sign-in page. */
export function GET(request: NextRequest) {
  const config = getConfig();
  const returnTo = resolveReturnTo(request.nextUrl.searchParams.get("returnTo"), config.allowedOrigins);
  return NextResponse.redirect(new URL(refreshPath(returnTo), config.publicUrl), 303);
}
