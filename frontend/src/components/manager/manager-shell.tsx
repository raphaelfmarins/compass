"use client";

import { ChevronsLeft, List, Plus, Search, X } from "lucide-react";
import dynamic from "next/dynamic";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useTranslations } from "next-intl";
import { createContext, Suspense, useContext, useEffect, useState } from "react";
import { Logo } from "@/components/logo";
import { NavCollapsedContext } from "@/components/nav-collapsed";
import { Sheet, SheetContent, SheetTitle } from "@/components/ui/sheet";
import { SITUATIONS_PATH } from "@/lib/manager";
import { cn } from "@/lib/utils";

/** Search is secondary UI: its JS loads on first open (⌘K, the sidebar or the drawer). */
const SearchDialog = dynamic(() => import("./search-dialog").then((m) => m.SearchDialog));

type Shell = { openDrawer: () => void; openSearch: () => void };
const ShellContext = createContext<Shell>({ openDrawer: () => {}, openSearch: () => {} });
export const useShell = () => useContext(ShellContext);

type Props = {
  recents: React.ReactNode;
  session: React.ReactNode;
  drawerAccount: React.ReactNode;
  children: React.ReactNode;
};

/**
 * Manager app frame: the sidebar on desktop (collapsible to a rail), and on phones a drawer with the same items that
 * pages open from their top bar. Also owns the search dialog and its ⌘K shortcut.
 */
export function ManagerShell({ recents, session, drawerAccount, children }: Props) {
  const t = useTranslations("manager.nav");
  const [collapsed, setCollapsed] = useState(false);
  const [drawer, setDrawer] = useState(false);
  const [search, setSearch] = useState<boolean>();

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "k") {
        event.preventDefault();
        setSearch(true);
      }
    };
    addEventListener("keydown", onKey);
    return () => removeEventListener("keydown", onKey);
  }, []);

  const openSearch = () => {
    setDrawer(false);
    setSearch(true);
  };

  return (
    <ShellContext value={{ openDrawer: () => setDrawer(true), openSearch }}>
      <div className="flex min-h-dvh">
        <nav
          aria-label={t("label")}
          className={cn(
            "sticky top-0 hidden h-dvh shrink-0 flex-col gap-0.5 border-r bg-card px-3.5 py-5 transition-[width] md:flex",
            collapsed ? "w-[72px] px-3" : "w-[232px]",
          )}
        >
          <NavCollapsedContext value={collapsed}>
            <NavItems collapsed={collapsed} onSearch={openSearch} recents={recents} />
            <div className="mt-auto border-t">{session}</div>
          </NavCollapsedContext>
          <button
            type="button"
            onClick={() => setCollapsed(!collapsed)}
            aria-expanded={!collapsed}
            className={cn("flex min-h-10 items-center gap-2.5 rounded-lg px-2.5 text-sm text-muted-foreground hover:bg-muted", collapsed && "justify-center")}
          >
            <ChevronsLeft className={cn("size-[18px]", collapsed && "rotate-180")} aria-hidden />
            <span className={collapsed ? "sr-only" : undefined}>{collapsed ? t("expand") : t("collapse")}</span>
          </button>
        </nav>

        <Sheet open={drawer} onOpenChange={setDrawer}>
          <SheetContent side="left" showCloseButton={false} aria-describedby={undefined} className="w-[300px] gap-0.5 bg-card px-3.5 py-4">
            <SheetTitle className="sr-only">{t("label")}</SheetTitle>
            {/* Following a link closes the drawer. */}
            <nav
              aria-label={t("label")}
              onClick={(event) => (event.target as Element).closest("a") && setDrawer(false)}
              className="flex h-full flex-col gap-0.5"
            >
              <NavItems
                collapsed={false}
                onSearch={openSearch}
                recents={recents}
                close={
                  <button
                    type="button"
                    onClick={() => setDrawer(false)}
                    aria-label={t("closeMenu")}
                    className="ml-auto flex size-11 items-center justify-center rounded-lg"
                  >
                    <X className="size-5" aria-hidden />
                  </button>
                }
              />
              <div className="mt-auto border-t">{drawerAccount}</div>
            </nav>
          </SheetContent>
        </Sheet>

        <div className="flex min-w-0 flex-1 flex-col">{children}</div>
      </div>
      {search !== undefined && <SearchDialog open={search} onOpenChange={setSearch} />}
    </ShellContext>
  );
}

type ItemsProps = { collapsed: boolean; onSearch: () => void; recents: React.ReactNode; close?: React.ReactNode };

function NavItems({ collapsed, onSearch, recents, close }: ItemsProps) {
  const t = useTranslations("manager.nav");
  const label = collapsed ? "sr-only" : "truncate";
  const item = cn("flex min-h-10 items-center gap-2.5 rounded-lg px-2.5 text-sm text-secondary-foreground hover:bg-muted", collapsed && "justify-center");
  return (
    <>
      <div className={cn("flex items-center gap-2.5 px-2 pb-4", collapsed && "justify-center px-0")}>
        <Logo />
        <span className={cn(label, "font-heading text-lg font-bold")}>Compass</span>
        {close}
      </div>
      <Link
        href="/"
        title={t("newSituation")}
        className={cn(
          "mb-1.5 flex min-h-11 items-center gap-2.5 rounded-[10px] border border-input bg-background px-2.5 text-sm font-semibold",
          collapsed && "justify-center",
        )}
      >
        <Plus className="size-[18px]" aria-hidden />
        <span className={label}>{t("newSituation")}</span>
      </Link>
      <button type="button" onClick={onSearch} title={`${t("search")} (⌘K)`} className={item}>
        <Search className="size-[18px]" aria-hidden />
        <span className={label}>{t("search")}</span>
        {!collapsed && (
          <kbd className="ml-auto rounded-md border bg-background px-1.5 text-xs text-muted-foreground max-md:hidden">⌘K</kbd>
        )}
      </button>
      <Suspense fallback={<AllSituationsLink className={item} label={label} />}>
        <CurrentAllSituationsLink className={item} label={label} />
      </Suspense>
      {!collapsed && (
        <>
          <h2 className="mx-2.5 mt-[18px] mb-1.5 text-xs font-semibold tracking-wider text-muted-foreground uppercase">{t("recents")}</h2>
          {recents}
        </>
      )}
    </>
  );
}

/** The pathname is request data: only this link waits for it, the rest of the frame stays in the static shell. */
function CurrentAllSituationsLink(props: { className: string; label: string }) {
  return <AllSituationsLink {...props} current={usePathname() === SITUATIONS_PATH} />;
}

function AllSituationsLink({ className, label, current }: { className: string; label: string; current?: boolean }) {
  const t = useTranslations("manager.nav");
  return (
    <Link
      href={SITUATIONS_PATH}
      title={t("allSituations")}
      aria-current={current ? "page" : undefined}
      className={cn(className, current && "bg-accent font-semibold text-accent-foreground")}
    >
      <List className="size-[18px]" aria-hidden />
      <span className={label}>{t("allSituations")}</span>
    </Link>
  );
}

/** Phone top bar: menu button, then the page's title or the logo, then its action. */
export function TopBar({ children, action }: { children?: React.ReactNode; action?: React.ReactNode }) {
  const t = useTranslations("manager.nav");
  const { openDrawer } = useShell();
  return (
    <header className="sticky top-0 z-10 flex min-h-[60px] items-center gap-1.5 border-b bg-card px-2.5 py-2 md:hidden">
      <button type="button" onClick={openDrawer} aria-label={t("openMenu")} className="flex size-11 shrink-0 items-center justify-center">
        <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden>
          <path d="M4 7h16M4 12h16M4 17h16" />
        </svg>
      </button>
      <div className="flex min-w-0 flex-1 items-center gap-2">
        {children ?? (
          <>
            <Logo size={24} />
            <span className="font-heading text-lg font-bold">Compass</span>
          </>
        )}
      </div>
      {action}
    </header>
  );
}
