"use client";

import { ChartColumn, ChevronsLeft, FileText, Settings } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useTranslations } from "next-intl";
import { useState } from "react";
import { NavCollapsedContext } from "@/components/nav-collapsed";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import { cn } from "@/lib/utils";

const ITEMS = [
  { href: "/admin/policy", key: "policy", Icon: FileText },
  { href: "/admin/insights", key: "insights", Icon: ChartColumn },
  { href: "/admin/settings", key: "settings", Icon: Settings },
] as const;

/** Left nav; collapses to an icon rail (always a rail on small screens). `session` holds the account menu. */
export function AdminNav({ session }: { session?: React.ReactNode }) {
  const t = useTranslations("nav");
  const pathname = usePathname();
  const [collapsed, setCollapsed] = useState(false);
  const label = cn("truncate", collapsed ? "hidden" : "hidden md:inline");
  const tip = collapsed ? undefined : "md:hidden";

  return (
    <nav
      aria-label={t("product")}
      data-collapsed={collapsed}
      className={cn(
        "group sticky top-0 flex h-dvh shrink-0 flex-col gap-0.5 border-r bg-card px-3 py-5 transition-[width]",
        collapsed ? "w-[72px]" : "w-[72px] md:w-[232px]",
      )}
    >
      <div className="mb-4 flex min-h-[52px] items-center gap-2.5 px-2 max-md:justify-center">
        <Logo />
        <span className={cn(label, "text-sm font-semibold")}>{t("product")}</span>
      </div>
      {ITEMS.map(({ href, key, Icon }) => {
        const active = pathname.startsWith(href);
        return (
          <Tooltip key={key}>
            <TooltipTrigger asChild>
              <Link
                href={href}
                prefetch
                aria-current={active ? "page" : undefined}
                className={cn(
                  "flex min-h-10 items-center gap-2.5 rounded-lg px-2.5 text-sm",
                  collapsed ? "justify-center" : "max-md:justify-center",
                  active ? "bg-accent font-semibold text-accent-foreground" : "text-secondary-foreground hover:bg-muted",
                )}
              >
                <Icon className="size-[18px]" aria-hidden />
                <span className={label}>{t(key)}</span>
              </Link>
            </TooltipTrigger>
            <TooltipContent side="right" className={tip}>
              {t(key)}
            </TooltipContent>
          </Tooltip>
        );
      })}
      <div className="mt-auto">
        <NavCollapsedContext value={collapsed}>{session}</NavCollapsedContext>
      </div>
      <button
        type="button"
        onClick={() => setCollapsed(!collapsed)}
        aria-expanded={!collapsed}
        className={cn(
          "hidden min-h-10 items-center gap-2.5 rounded-lg px-2.5 text-sm text-muted-foreground hover:bg-muted md:flex",
          collapsed && "justify-center",
        )}
      >
        <ChevronsLeft className={cn("size-[18px]", collapsed && "rotate-180")} aria-hidden />
        <span className={collapsed ? "sr-only" : undefined}>{collapsed ? t("expand") : t("collapse")}</span>
      </button>
    </nav>
  );
}

function Logo() {
  return (
    <svg width="28" height="28" viewBox="0 0 48 48" aria-hidden className="shrink-0">
      <circle cx="24" cy="24" r="22" fill="var(--primary)" />
      <polygon points="24,9 29,24 24,39 19,24" fill="var(--background)" />
      <polygon points="24,9 29,24 19,24" fill="#9FD3C2" />
    </svg>
  );
}
