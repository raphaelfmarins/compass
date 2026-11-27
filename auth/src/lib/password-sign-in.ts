import { z } from "zod";
import type { AccessToken } from "./access-cookie";
import { signInWithPassword } from "./cognito";
import type { Config } from "./config";
import { findDemoUser } from "./demo-users";
import { matchesDevPassword, signDevAccessToken } from "./dev-tokens";
import { emailSchema } from "./email-routing";

export const passwordCredentialsSchema = z.object({
  email: emailSchema,
  password: z.string().min(1).max(256),
});

/** Only demo accounts sign in with a password: against the dev password locally, against Cognito otherwise. */
export async function authenticateWithPassword(config: Config, credentials: unknown): Promise<AccessToken | null> {
  const parsed = passwordCredentialsSchema.safeParse(credentials);
  if (!parsed.success) return null;
  const { email, password } = parsed.data;
  const user = findDemoUser(email);
  if (!user) return null;
  if (config.mode === "cognito") return signInWithPassword(config.cognito, email, password);
  return matchesDevPassword(password, config.devPassword) ? signDevAccessToken(user, config.publicUrl) : null;
}
