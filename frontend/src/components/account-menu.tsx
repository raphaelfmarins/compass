"use client";

import { Check, FileText, LogOut, MessageSquare, SlidersHorizontal } from "lucide-react";
import Link from "next/link";
import { useTranslations } from "next-intl";
import { DropdownMenu as DropdownMenuPrimitive } from "radix-ui";
import { useContext, useTransition } from "react";
import { switchApp } from "@/app/[locale]/actions";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Sheet, SheetClose, SheetContent, SheetTitle, SheetTrigger } from "@/components/ui/sheet";
import { initials } from "@/lib/account";
import { type App, isApp } from "@/lib/app-choice";
import type { Account } from "@/lib/token";
import { cn } from "@/lib/utils";
import { NavCollapsedContext } from "./nav-collapsed";

/**
 * `preferencesHref` adds a Preferences item above Sign out. `currentApp`, given only to users with both roles, adds the
 * Admin/Manager switch with that app checked.
 */
type Props = { account: Account; authUrl: string; preferencesHref?: string; currentApp?: App };

const signOutClass = "flex min-h-10 w-full items-center gap-2.5 rounded-lg px-2.5 text-sm";

const APPS = [
  { app: "admin", Icon: FileText },
  { app: "manager", Icon: MessageSquare },
] as const;

function appItemClass(checked: boolean) {
  return cn(signOutClass, "text-left outline-hidden", checked ? "bg-accent font-semibold text-accent-foreground" : "text-secondary-foreground");
}

/** Opens the other app; choosing the current one does nothing. */
function useSwitchApp(currentApp: App | undefined) {
  const [, startTransition] = useTransition();
  return (app: string) => {
    if (isApp(app) && app !== currentApp) startTransition(() => switchApp(app));
  };
}

function AppItemContent({ app, Icon, checked }: (typeof APPS)[number] & { checked: boolean }) {
  const t = useTranslations("session");
  return (
    <>
      <Icon className="size-[18px]" aria-hidden />
      {t(app)}
      {checked && <Check className="ml-auto size-4" aria-hidden />}
    </>
  );
}

/**
 * Sidebar account menu: avatar and name (avatar only when collapsed). Opens above, as wide as the sidebar (240px when
 * collapsed), with the email and Sign out. Radix handles focus, Esc and outside clicks.
 */
export function AccountMenu({ account, authUrl, preferencesHref, currentApp }: Props) {
  const t = useTranslations("session");
  const collapsed = useContext(NavCollapsedContext);
  const openApp = useSwitchApp(currentApp);
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <button
          type="button"
          title={t("account")}
          className={cn(
            "flex min-h-[52px] w-full items-center gap-2.5 px-2 pt-2 pb-1.5 text-left hover:bg-muted",
            collapsed && "justify-center px-0",
          )}
        >
          <Avatar account={account} />
          <span className={collapsed ? "sr-only" : "min-w-0 truncate text-sm font-semibold"}>{account.name ?? t("account")}</span>
        </button>
      </DropdownMenuTrigger>
      <DropdownMenuContent
        side="top"
        align="start"
        className={cn("rounded-xl p-1.5 shadow-[0_8px_24px_rgba(22,33,28,0.16)]", collapsed ? "w-60" : "w-(--radix-dropdown-menu-trigger-width)")}
      >
        <Identity account={account} className="px-1 py-1.5" />
        <DropdownMenuSeparator className="mx-0 my-1.5" />
        {currentApp && (
          <>
            <DropdownMenuPrimitive.RadioGroup aria-label={t("app")} value={currentApp} onValueChange={openApp} className="flex flex-col gap-0.5">
              {APPS.map((item) => (
                <DropdownMenuPrimitive.RadioItem
                  key={item.app}
                  value={item.app}
                  className={cn(appItemClass(item.app === currentApp), "focus:bg-accent focus:text-accent-foreground")}
                >
                  <AppItemContent {...item} checked={item.app === currentApp} />
                </DropdownMenuPrimitive.RadioItem>
              ))}
            </DropdownMenuPrimitive.RadioGroup>
            <DropdownMenuSeparator className="mx-0 my-1.5" />
          </>
        )}
        {preferencesHref && (
          <DropdownMenuItem asChild>
            <Link href={preferencesHref} className={cn(signOutClass, "text-secondary-foreground")}>
              <SlidersHorizontal className="size-[18px]" aria-hidden />
              {t("preferences")}
            </Link>
          </DropdownMenuItem>
        )}
        <SignOutForm authUrl={authUrl}>
          <DropdownMenuItem asChild onSelect={(event) => event.preventDefault()}>
            <button type="submit" className={cn(signOutClass, "text-secondary-foreground")}>
              <LogOut className="size-[18px]" aria-hidden />
              {t("signOut")}
            </button>
          </DropdownMenuItem>
        </SignOutForm>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}

/** Phone: the header avatar opens a bottom sheet with the same content and Close. */
export function AccountSheet({ account, authUrl, preferencesHref, currentApp }: Props) {
  const t = useTranslations("session");
  const openApp = useSwitchApp(currentApp);
  return (
    <Sheet>
      <SheetTrigger asChild>
        <button
          type="button"
          aria-label={t("account")}
          title={t("account")}
          className="flex size-11 items-center justify-center rounded-full"
        >
          <Avatar account={account} />
        </button>
      </SheetTrigger>
      <SheetContent side="bottom" showCloseButton={false} aria-describedby={undefined} className="gap-1 rounded-t-[22px] px-5 pt-3 pb-6">
        <div aria-hidden className="mb-2 h-[5px] w-10 self-center rounded-full bg-input" />
        <SheetTitle className="sr-only">{t("account")}</SheetTitle>
        <Identity account={account} className="min-h-[52px] px-2.5 py-1" />
        <div aria-hidden className="my-1.5 h-px bg-border" />
        {currentApp && (
          <>
            <div role="radiogroup" aria-label={t("app")} className="flex flex-col gap-0.5">
              {APPS.map((item) => (
                <button
                  key={item.app}
                  type="button"
                  role="radio"
                  aria-checked={item.app === currentApp}
                  onClick={() => openApp(item.app)}
                  className={cn(appItemClass(item.app === currentApp), "min-h-11", item.app !== currentApp && "text-muted-foreground hover:bg-muted")}
                >
                  <AppItemContent {...item} checked={item.app === currentApp} />
                </button>
              ))}
            </div>
            <div aria-hidden className="my-1.5 h-px bg-border" />
          </>
        )}
        {preferencesHref && (
          <SheetClose asChild>
            <Link href={preferencesHref} className={cn(signOutClass, "min-h-11 text-muted-foreground hover:bg-muted")}>
              <SlidersHorizontal className="size-[18px]" aria-hidden />
              {t("preferences")}
            </Link>
          </SheetClose>
        )}
        <SignOutForm authUrl={authUrl}>
          <button type="submit" className={cn(signOutClass, "min-h-11 text-muted-foreground hover:bg-muted")}>
            <LogOut className="size-[18px]" aria-hidden />
            {t("signOut")}
          </button>
        </SignOutForm>
        <SheetClose className="flex min-h-11 items-center self-center px-3 text-[15px] font-medium text-primary">{t("close")}</SheetClose>
      </SheetContent>
    </Sheet>
  );
}

/** Top-level POST to the auth service, which clears the session and comes back to this page. */
function SignOutForm({ authUrl, children }: { authUrl: string; children: React.ReactNode }) {
  return (
    <form
      method="post"
      action={new URL("/session/signout", authUrl).toString()}
      onSubmit={(event) => {
        (event.currentTarget.elements.namedItem("returnTo") as HTMLInputElement).value = location.href;
      }}
    >
      <input type="hidden" name="returnTo" />
      {children}
    </form>
  );
}

function Identity({ account, className }: { account: Account; className?: string }) {
  return (
    <div className={cn("flex items-center gap-2.5", className)}>
      <Avatar account={account} />
      <span className="flex min-w-0 flex-col">
        {account.name && <span className="truncate text-sm font-semibold">{account.name}</span>}
        {account.email && <span className="truncate text-xs text-muted-foreground">{account.email}</span>}
      </span>
    </div>
  );
}

function Avatar({ account }: { account: Account }) {
  return (
    <span
      aria-hidden
      className="flex size-8 shrink-0 items-center justify-center rounded-full bg-accent text-[13px] font-bold text-accent-foreground"
    >
      {initials(account)}
    </span>
  );
}
