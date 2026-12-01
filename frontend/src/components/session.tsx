import { getRoles } from "@/lib/api/client";
import { type App, hasBothRoles } from "@/lib/app-choice";
import { getAccessToken, requiredEnv } from "@/lib/auth";
import { accountOf, expiryOf } from "@/lib/token";
import { AccountMenu, AccountSheet } from "./account-lazy";
import { SessionControls } from "./session-controls";

/** `app` is the app this session UI is in. */
type Props = { app: App; preferencesHref?: string };

/** The current app for the Admin/Manager switch, only for users with both roles. */
async function switchableApp(app: App): Promise<App | undefined> {
  return hasBothRoles(await getRoles()) ? app : undefined;
}

/**
 * Per-request session UI: passes only the token expiry, name, email, the switchable app and the auth URL (runtime env)
 * to the browser.
 */
export async function Session({ app, preferencesHref }: Props) {
  const [token, currentApp] = await Promise.all([getAccessToken(), switchableApp(app)]);
  return (
    <SessionControls
      authUrl={requiredEnv("AUTH_URL")}
      expiresAt={expiryOf(token)}
      account={accountOf(token)}
      preferencesHref={preferencesHref}
      currentApp={currentApp}
    />
  );
}

/** Phone header avatar with the account sheet. */
export async function PhoneAccount({ app, preferencesHref }: Props) {
  const [token, currentApp] = await Promise.all([getAccessToken(), switchableApp(app)]);
  return (
    <AccountSheet
      authUrl={requiredEnv("AUTH_URL")}
      account={accountOf(token)}
      preferencesHref={preferencesHref}
      currentApp={currentApp}
    />
  );
}

/** The account menu alone, for the Manager app's phone drawer (the sidebar's Session runs the refresh). */
export async function DrawerAccount({ app, preferencesHref }: Props) {
  const [token, currentApp] = await Promise.all([getAccessToken(), switchableApp(app)]);
  return (
    <AccountMenu
      authUrl={requiredEnv("AUTH_URL")}
      account={accountOf(token)}
      preferencesHref={preferencesHref}
      currentApp={currentApp}
    />
  );
}
