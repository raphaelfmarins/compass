"use client";

import { LogOut } from "lucide-react";
import { usePathname, useSearchParams } from "next/navigation";
import { useTranslations } from "next-intl";
import { useEffect, useRef, useState } from "react";
import type { SessionRefresh } from "@/lib/session-refresh";

type Props = { authUrl: string; expiresAt?: number };

/**
 * Sign-out and silent session refresh. The refresh logic loads after hydration, off the critical path; only the token
 * expiry reaches the browser, never the token.
 */
export function SessionControls({ authUrl, expiresAt }: Props) {
  const t = useTranslations("session");
  const [revoked, setRevoked] = useState(false);
  const session = useRef<SessionRefresh>(undefined);
  const pathname = usePathname();
  const searchParams = useSearchParams();

  useEffect(() => {
    if (expiresAt === undefined) return;
    let stopped = false;
    void import("@/lib/session-refresh").then(({ startSessionRefresh }) => {
      if (stopped) return;
      session.current = startSessionRefresh(expiresAt, {
        authUrl,
        fetch: (input, init) => fetch(input, init),
        now: Date.now,
        random: Math.random,
        setTimeout: (run, ms) => window.setTimeout(run, ms),
        clearTimeout: (id) => window.clearTimeout(id as number),
        href: () => location.href,
        assign: (url) => location.assign(url),
        onRevoked: () => setRevoked(true),
      });
    });
    const onVisible = () => document.visibilityState === "visible" && session.current?.refreshIfDue();
    document.addEventListener("visibilitychange", onVisible);
    return () => {
      stopped = true;
      session.current?.stop();
      document.removeEventListener("visibilitychange", onVisible);
    };
  }, [authUrl, expiresAt]);

  useEffect(() => session.current?.onNavigate(), [pathname, searchParams]);

  if (revoked) {
    return (
      <div role="alert" className="fixed inset-0 z-50 flex flex-col items-center justify-center gap-3 bg-background p-6 text-center">
        <p className="text-lg font-semibold">{t("revoked")}</p>
        <a href={new URL("/sign-in", authUrl).toString()} className="text-sm text-primary underline">
          {t("otherAccount")}
        </a>
      </div>
    );
  }

  return (
    <form
      method="post"
      action={new URL("/session/signout", authUrl).toString()}
      onSubmit={(event) => {
        event.currentTarget.returnTo.value = location.href;
      }}
    >
      <input type="hidden" name="returnTo" />
      <button
        type="submit"
        aria-label={t("signOut")}
        title={t("signOut")}
        className="flex min-h-10 w-full items-center gap-2.5 rounded-lg px-2.5 text-sm text-muted-foreground group-data-[collapsed=true]:justify-center hover:bg-muted max-md:justify-center"
      >
        <LogOut className="size-[18px]" aria-hidden />
        <span className="hidden truncate group-data-[collapsed=true]:hidden md:inline">{t("signOut")}</span>
      </button>
    </form>
  );
}
