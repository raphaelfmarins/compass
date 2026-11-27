"use server";

import { AuthError } from "next-auth";
import { signIn } from "@/auth";
import { getConfig } from "@/lib/config";
import { emailSchema, routeEmail } from "@/lib/email-routing";
import { continuePath, resolveReturnTo } from "@/lib/return-to";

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

  await signIn(
    "cognito",
    { redirectTo: continuePath(returnTo) },
    { identity_provider: route.identityProvider, login_hint: email.data },
  );
  return {};
}

/** `redirectTo` is followed with a full page load: /continue is a route handler, which client navigation cannot render. */
export type PasswordStepState = { error?: "credentials"; redirectTo?: string };

export async function continueWithPassword(_: PasswordStepState, form: FormData): Promise<PasswordStepState> {
  const returnTo = resolveReturnTo(form.get("returnTo"), getConfig().allowedOrigins);
  try {
    const redirectTo = await signIn("password", {
      email: form.get("email"),
      password: form.get("password"),
      redirectTo: continuePath(returnTo),
      redirect: false,
    });
    return { redirectTo };
  } catch (error) {
    if (error instanceof AuthError) return { error: "credentials" };
    throw error;
  }
}
