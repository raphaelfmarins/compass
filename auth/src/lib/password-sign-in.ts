import { z } from "zod";
import { signInWithPassword } from "./cognito";
import type { Config } from "./config";
import { findDemoUser } from "./demo-users";
import { matchesDevPassword, signDevTokens } from "./dev-tokens";
import { emailSchema } from "./email-routing";
import { devTokenSettings } from "./session";
import type { TokenSet } from "./session-cookies";

export const passwordCredentialsSchema = z.object({
  email: emailSchema,
  password: z.string().min(1).max(256),
});

/** Only demo accounts sign in with a password: against the dev password locally, against Cognito otherwise. */
export async function authenticateWithPassword(config: Config, credentials: unknown): Promise<TokenSet | null> {
  const parsed = passwordCredentialsSchema.safeParse(credentials);
  if (!parsed.success) return null;
  const { email, password } = parsed.data;
  const user = findDemoUser(email);
  if (!user) return null;
  if (config.mode === "cognito") return signInWithPassword(config.cognito, email, password);
  return matchesDevPassword(password, config.devPassword) ? signDevTokens(user, devTokenSettings(config)) : null;
}
