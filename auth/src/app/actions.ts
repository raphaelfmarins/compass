"use server";

import { cookies, headers } from "next/headers";
import { redirect } from "next/navigation";
import { getAuth } from "@/auth";
import { getConfig } from "@/lib/config";
import { emailSchema, routeEmail } from "@/lib/email-routing";
import { authenticateWithPassword } from "@/lib/password-sign-in";
import { handoffPath, resolveReturnTo } from "@/lib/return-to";
import { sessionCookies } from "@/lib/session-cookies";

// Server Actions only accept same-origin POSTs (Next.js checks Origin against Host), which covers CSRF.

export type EmailStepState = { step?: "password"; email?: string; error?: "invalid" | "unknown" };

export async function continueWithEmail(_: EmailStepState, form: FormData): Promise<EmailStepState> {
  const config = getConfig();
  const returnTo = resolveReturnTo(form.get("returnTo"), config.allowedOrigins);
  const email = emailSchema.safeParse(form.get("email"));
  if (!email.success) return { error: "invalid", email: String(form.get("email") ?? "") };

  const route = routeEmail(email.data, config.federatedDomains);
  if (route.kind === "unknown") return { error: "unknown", email: email.data };
  if (route.kind === "password") return { step: "password", email: email.data };

  const { url } = await getAuth().api.signInSocial({
    body: {
      provider: "cognito",
      callbackURL: handoffPath(returnTo),
      // Cognito's provider ignores `loginHint`, so it travels as a plain authorization parameter.
      additionalParams: { identity_provider: route.identityProvider, login_hint: email.data },
      disableRedirect: true,
    },
    headers: await headers(),
  });
  redirect(url!);
}

/** `redirectTo` is followed with a full page load: it is another origin, which client navigation cannot render. */
export type PasswordStepState = { error?: "credentials"; redirectTo?: string };

export async function continueWithPassword(_: PasswordStepState, form: FormData): Promise<PasswordStepState> {
  const config = getConfig();
  const returnTo = resolveReturnTo(form.get("returnTo"), config.allowedOrigins);
  const tokens = await authenticateWithPassword(config, {
    email: form.get("email"),
    password: form.get("password"),
  });
  if (!tokens) return { error: "credentials" };

  const jar = await cookies();
  for (const cookie of await sessionCookies(config, tokens)) jar.set(cookie.name, cookie.value, cookie.options);
  return { redirectTo: returnTo };
}
