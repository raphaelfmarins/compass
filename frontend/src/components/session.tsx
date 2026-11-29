import { getAccessToken, requiredEnv } from "@/lib/auth";
import { accountOf, expiryOf } from "@/lib/token";
import { AccountMenu, AccountSheet } from "./account-lazy";
import { SessionControls } from "./session-controls";

type Props = { preferencesHref?: string };

/** Per-request session UI: passes only the token expiry, name, email and the auth URL (runtime env) to the browser. */
export async function Session({ preferencesHref }: Props) {
  const token = await getAccessToken();
  return (
    <SessionControls
      authUrl={requiredEnv("AUTH_URL")}
      expiresAt={expiryOf(token)}
      account={accountOf(token)}
      preferencesHref={preferencesHref}
    />
  );
}

/** Phone header avatar with the account sheet. */
export async function PhoneAccount({ preferencesHref }: Props) {
  const token = await getAccessToken();
  return <AccountSheet authUrl={requiredEnv("AUTH_URL")} account={accountOf(token)} preferencesHref={preferencesHref} />;
}

/** The account menu alone, for the Manager app's phone drawer (the sidebar's Session runs the refresh). */
export async function DrawerAccount({ preferencesHref }: Props) {
  const token = await getAccessToken();
  return <AccountMenu authUrl={requiredEnv("AUTH_URL")} account={accountOf(token)} preferencesHref={preferencesHref} />;
}
