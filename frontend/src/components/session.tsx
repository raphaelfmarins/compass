import { getAccessToken, requiredEnv } from "@/lib/auth";
import { expiryOf } from "@/lib/token";
import { SessionControls } from "./session-controls";

/** Per-request session UI: passes only the token expiry and the auth URL (runtime env) to the browser. */
export async function Session() {
  const token = await getAccessToken();
  return <SessionControls authUrl={requiredEnv("AUTH_URL")} expiresAt={expiryOf(token)} />;
}
