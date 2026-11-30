"use client";

import { usePathname, useSearchParams } from "next/navigation";
import { useTranslations } from "next-intl";
import { useEffect, useRef, useState } from "react";
import type { App } from "@/lib/app-choice";
import type { SessionRefresh } from "@/lib/session-refresh";
import type { Account } from "@/lib/token";
import { AccountMenu } from "./account-lazy";

type Props = { authUrl: string; expiresAt?: number; account: Account; preferencesHref?: string; currentApp?: App };

/**
 * Sidebar account menu (with sign-out) and silent session refresh. The refresh logic loads after hydration, off the
 * critical path; only the token expiry, name and email reach the browser, never the token.
 */
export function SessionControls({ authUrl, expiresAt, account, preferencesHref, currentApp }: Props) {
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
    <div className="max-md:hidden">
      <AccountMenu account={account} authUrl={authUrl} preferencesHref={preferencesHref} currentApp={currentApp} />
    </div>
  );
}
