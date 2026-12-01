import type { Role } from "@/lib/api/types";
import { ADMIN_HOME, MANAGER_HOME } from "@/lib/token";

export type App = "admin" | "manager";

/** Session cookie with the app a user with both roles chose. A UI preference only, never authorization. */
export const APP_COOKIE = "compass_app";

export const APP_HOME: Record<App, string> = { admin: ADMIN_HOME, manager: MANAGER_HOME };

export function isApp(value: unknown): value is App {
  return value === "admin" || value === "manager";
}

export function hasBothRoles(roles: Role[]): boolean {
  return roles.includes("ADMIN") && roles.includes("MANAGER");
}

/** Where the landing page "/" sends the user: Admin for admins, unless they are also managers who chose Manager this session. */
export function landingRedirect(roles: Role[], chosenApp: string | undefined): string | undefined {
  if (!roles.includes("ADMIN")) return undefined;
  return roles.includes("MANAGER") && chosenApp === "manager" ? undefined : ADMIN_HOME;
}
