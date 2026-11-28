import { getAccessToken, requiredEnv } from "@/lib/auth";
import { accountOf, expiryOf } from "@/lib/token";
import { AccountSheet } from "./account-lazy";
import { SessionControls } from "./session-controls";

/** Per-request session UI: passes only the token expiry, name, email and the auth URL (runtime env) to the browser. */
export async function Session() {
  const token = await getAccessToken();
  return <SessionControls authUrl={requiredEnv("AUTH_URL")} expiresAt={expiryOf(token)} account={accountOf(token)} />;
}

/** Phone header avatar with the account sheet. */
export async function PhoneAccount() {
  const token = await getAccessToken();
  return <AccountSheet authUrl={requiredEnv("AUTH_URL")} account={accountOf(token)} />;
}
