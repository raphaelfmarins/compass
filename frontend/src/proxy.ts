import { NextResponse, type NextRequest } from "next/server";
import { ApiError, send } from "@/lib/api/client";
import type { Role, Roles } from "@/lib/api/types";
import { APP_COOKIE, landingRedirect } from "@/lib/app-choice";
import { requiredEnv } from "@/lib/auth";
import { LOCALE_COOKIE, localizedPath, resolveLocale } from "@/lib/locale";
import { logger } from "@/lib/logger";
import { publicUrl, RETURN_TO_HEADER } from "@/lib/sign-in-url";
import { MANAGER_HOME } from "@/lib/token";

/** Keeps the landing page responsive when the API is slow; the page's own gates take over. */
const ROLES_TIMEOUT_MS = 1000;

/**
 * Sends admins from the landing page to the Admin app before any HTML is sent, serves every page from its hidden
 * locale segment (the manager's language cookie) and passes the public page URL to Server Components so a sign-in
 * redirect can bring the user back.
 */
export async function proxy(request: NextRequest) {
  const pageUrl = publicUrl(request.url, request.headers);
  if (isLandingNavigation(request)) {
    const target = await landingTarget(request);
    if (target) return NextResponse.redirect(new URL(target, pageUrl));
  }

  const headers = new Headers(request.headers);
  headers.set(RETURN_TO_HEADER, pageUrl);
  const url = request.nextUrl.clone();
  url.pathname = localizedPath(url.pathname, resolveLocale(request.cookies.get(LOCALE_COOKIE)?.value));
  return NextResponse.rewrite(url, { request: { headers } });
}

/** A document or RSC navigation to "/": never a server action POST (it must not be redirected) nor a prefetch. */
function isLandingNavigation(request: NextRequest): boolean {
  return (
    request.nextUrl.pathname === MANAGER_HOME &&
    (request.method === "GET" || request.method === "HEAD") &&
    !request.headers.has("next-router-prefetch")
  );
}

/**
 * Where the landing page sends the signed-in user. Undefined without a token or when the roles cannot be read: the
 * page then serves as usual and its server-side gates sign the user in or redirect.
 */
async function landingTarget(request: NextRequest): Promise<string | undefined> {
  try {
    const token = request.cookies.get(requiredEnv("AUTH_COOKIE_NAME"))?.value;
    if (!token) return undefined;
    const roles = await timedRoles(token);
    return roles && landingRedirect(roles, request.cookies.get(APP_COOKIE)?.value);
  } catch (error) {
    logger.warn({ err: error instanceof Error ? error.message : String(error) }, "Landing redirect skipped");
    return undefined;
  }
}

/**
 * Roles of the token's user; undefined when the token expired (401). Logs only the duration and outcome of every
 * lookup, to calibrate ROLES_TIMEOUT_MS.
 */
async function timedRoles(token: string): Promise<Role[] | undefined> {
  const startedAt = performance.now();
  let outcome = "failed";
  try {
    const response = await send(token, "/me/roles", { signal: AbortSignal.timeout(ROLES_TIMEOUT_MS) });
    const { roles } = (await response.json()) as Partial<Roles>;
    if (!Array.isArray(roles)) throw new Error("API answered without roles");
    outcome = "ok";
    return roles;
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) {
      outcome = "unauthorized";
      return undefined;
    }
    if (error instanceof DOMException && error.name === "TimeoutError") outcome = "timeout";
    throw error;
  } finally {
    logger.info({ durationMs: Math.round(performance.now() - startedAt), outcome }, "Landing roles lookup");
  }
}

export const config = { matcher: "/((?!_next/|api/|health|favicon.ico).*)" };
