import "server-only";
import { cookies, headers } from "next/headers";
import { redirect } from "next/navigation";
import { RETURN_TO_HEADER, signInUrl } from "./sign-in-url";

/** Reads the access token set by the separate auth service; sends the user to sign in when missing. */
export async function getAccessToken(): Promise<string> {
  const token = (await cookies()).get(requiredEnv("AUTH_COOKIE_NAME"))?.value;
  if (!token) return redirectToSignIn();
  return token;
}

/** Redirects to the auth service with `returnTo` set to the current page. */
export async function redirectToSignIn(): Promise<never> {
  const returnTo = (await headers()).get(RETURN_TO_HEADER);
  redirect(signInUrl(requiredEnv("AUTH_URL"), returnTo));
}

export function requiredEnv(name: string): string {
  const value = process.env[name];
  if (!value) throw new Error(`Missing environment variable ${name}`);
  return value;
}
