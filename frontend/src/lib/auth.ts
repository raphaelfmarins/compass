import "server-only";
import { cookies } from "next/headers";
import { redirect } from "next/navigation";

/** Reads the access token set by the separate auth service; sends the user to sign in when missing. */
export async function getAccessToken(): Promise<string> {
  const token = (await cookies()).get(requiredEnv("AUTH_COOKIE_NAME"))?.value;
  if (!token) redirectToSignIn();
  return token;
}

export function redirectToSignIn(): never {
  redirect(requiredEnv("AUTH_URL"));
}

export function requiredEnv(name: string): string {
  const value = process.env[name];
  if (!value) throw new Error(`Missing environment variable ${name}`);
  return value;
}
