"use client";

import { LockKeyhole } from "lucide-react";
import { useActionState, useEffect, useState } from "react";
import { continueWithEmail, continueWithPassword, type EmailStepState } from "@/app/actions";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { DEMO_USERS } from "@/lib/demo-users";
import type { SignInError } from "@/lib/sign-in-error";

type Props = { returnTo: string; error?: SignInError };

export function SignIn({ returnTo, error }: Props) {
  const [emailState, submitEmail, emailPending] = useActionState(continueWithEmail, {});
  const [dismissed, setDismissed] = useState<EmailStepState | null>(null);
  const passwordEmail = emailState.step === "password" && emailState !== dismissed ? emailState.email : undefined;

  return (
    <main className="mx-auto flex min-h-dvh w-full max-w-sm flex-col gap-8 px-6 pt-16 pb-8">
      <Logo />
      {passwordEmail ? (
        <PasswordStep email={passwordEmail} returnTo={returnTo} onChange={() => setDismissed(emailState)} />
      ) : (
        <form action={submitEmail} className="flex flex-col gap-4" noValidate>
          <input type="hidden" name="returnTo" value={returnTo} />
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="email">Work email</Label>
            <Input
              id="email"
              name="email"
              type="email"
              autoComplete="email"
              autoFocus
              required
              placeholder="name@yourcompany.com"
              defaultValue={emailState.email}
              key={emailState.email}
              aria-invalid={!!emailState.error}
              aria-describedby="email-message"
              className="h-12 bg-card text-base"
            />
            <EmailMessage state={emailState} pageError={emailState.error ? undefined : error} />
          </div>
          <Button type="submit" disabled={emailPending} className="h-12 rounded-xl text-base">
            Continue
          </Button>
        </form>
      )}
      <p className="flex gap-2 text-sm text-secondary-foreground">
        <LockKeyhole className="mt-0.5 size-4 shrink-0 text-primary" />
        Compass never shares your conversations with your employer.
      </p>
      <DemoAccounts returnTo={returnTo} action={submitEmail} pending={emailPending} />
    </main>
  );
}

function EmailMessage({ state, pageError }: { state: EmailStepState; pageError?: SignInError }) {
  if (pageError === "access_revoked") {
    return (
      <div id="email-message" role="alert" className="mt-1 rounded-xl bg-removed-soft p-3.5 text-sm text-removed-foreground">
        <p className="font-semibold">No access to Compass</p>
        <p>Your access was removed. If this is a mistake, ask HR.</p>
      </div>
    );
  }
  if (state.error === "unknown") {
    return (
      <div id="email-message" role="alert" className="mt-1 rounded-xl bg-removed-soft p-3.5 text-sm text-removed-foreground">
        <p className="font-semibold">Company not found</p>
        <p>Use your work email. If it&apos;s correct, ask HR about Compass.</p>
      </div>
    );
  }
  const text =
    state.error === "invalid" ? "Enter a valid email." : pageError ? "Sign-in didn't finish. Try again." : undefined;
  return (
    <p id="email-message" role={text ? "alert" : undefined} className={text ? "text-sm text-removed-foreground" : "text-sm text-muted-foreground"}>
      {text ?? "We'll find your company from it."}
    </p>
  );
}

function PasswordStep({ email, returnTo, onChange }: { email: string; returnTo: string; onChange: () => void }) {
  const [state, submit, pending] = useActionState(continueWithPassword, {});
  useEffect(() => {
    if (state.redirectTo) window.location.assign(state.redirectTo);
  }, [state]);
  return (
    <form action={submit} className="flex flex-col gap-4">
      <input type="hidden" name="returnTo" value={returnTo} />
      <input type="hidden" name="email" value={email} />
      <div className="flex items-center justify-between gap-3 rounded-xl border bg-card px-3.5 py-1">
        <span className="truncate">{email}</span>
        <Button type="button" variant="link" onClick={onChange} className="h-11 px-0">
          Change
        </Button>
      </div>
      <div className="flex flex-col gap-1.5">
        <Label htmlFor="password">Password</Label>
        <Input
          id="password"
          name="password"
          type="password"
          autoComplete="current-password"
          autoFocus
          required
          aria-invalid={!!state.error}
          aria-describedby={state.error ? "password-error" : undefined}
          className="h-12 bg-card text-base"
        />
        {state.error && (
          <p id="password-error" role="alert" className="text-sm text-removed-foreground">
            Wrong email or password.
          </p>
        )}
      </div>
      <Button type="submit" disabled={pending || !!state.redirectTo} className="h-12 rounded-xl text-base">
        Sign in
      </Button>
    </form>
  );
}

type DemoProps = { returnTo: string; action: (form: FormData) => void; pending: boolean };

function DemoAccounts({ returnTo, action, pending }: DemoProps) {
  const [open, setOpen] = useState(false);
  return (
    <div className="mt-auto flex flex-col gap-2">
      {open ? (
        <form action={action} className="flex flex-col rounded-xl border bg-card px-3.5 py-1">
          <input type="hidden" name="returnTo" value={returnTo} />
          {DEMO_USERS.map((user) => (
            <button
              key={user.email}
              type="submit"
              name="email"
              value={user.email}
              disabled={pending}
              className="flex min-h-11 items-center justify-between border-b text-left last:border-b-0"
            >
              <span className="font-semibold">{user.name}</span>
              <span className="text-sm text-muted-foreground">{user.email}</span>
            </button>
          ))}
        </form>
      ) : (
        <Button type="button" variant="link" onClick={() => setOpen(true)} className="h-11 self-start px-0">
          Use a demo account
        </Button>
      )}
      <p className="text-xs text-muted-foreground">
        Varanda Retail Group demo workspace. All people and policies are synthetic.
      </p>
    </div>
  );
}

function Logo() {
  return (
    <div className="flex flex-col gap-4">
      <svg width="48" height="48" viewBox="0 0 48 48" role="img" aria-label="Compass">
        <circle cx="24" cy="24" r="22" fill="#1D5B4C" />
        <polygon points="24,9 29,24 24,39 19,24" fill="#F4F6F3" />
        <polygon points="24,9 29,24 19,24" fill="#9FD3C2" />
      </svg>
      <h1 className="font-heading text-3xl font-bold">Compass</h1>
    </div>
  );
}
