"use server";

import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import { APP_COOKIE, APP_HOME, isApp, type App } from "@/lib/app-choice";

/** Account menu switch for users with both roles: remembers the app for this browser session and opens it. */
export async function switchApp(app: App) {
  if (!isApp(app)) throw new Error("Unknown app");
  (await cookies()).set(APP_COOKIE, app, {
    path: "/",
    sameSite: "lax",
    secure: process.env.NODE_ENV === "production",
    httpOnly: true,
  });
  redirect(APP_HOME[app]);
}
