"use client";

import { ChartColumn, ChevronsLeft, FileText, Settings } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useTranslations } from "next-intl";
import { useState } from "react";
import { Logo } from "@/components/logo";
import { NavCollapsedContext } from "@/components/nav-collapsed";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import { cn } from "@/lib/utils";

const ITEMS = [
  { href: "/admin/policy", key: "policy", Icon: FileText },
  { href: "/admin/insights", key: "insights", Icon: ChartColumn },
  { href: "/admin/settings", key: "settings", Icon: Settings },
] as const;

/**
 * Left nav; collapses to an icon rail (always a rail on small screens). The footer row holds the account menu
 * (`session`) and the collapse toggle, stacked when collapsed.
 */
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
      <div className={cn("mt-auto flex items-center gap-1 border-t max-md:hidden", collapsed && "flex-col")}>
        <div className="w-full min-w-0 flex-1">
          <NavCollapsedContext value={collapsed}>{session}</NavCollapsedContext>
        </div>
        <button
          type="button"
          onClick={() => setCollapsed(!collapsed)}
          aria-expanded={!collapsed}
          aria-label={t("toggle")}
          title={t("toggle")}
          className="flex size-9 shrink-0 items-center justify-center rounded-lg text-muted-foreground hover:bg-muted"
        >
          <ChevronsLeft className={cn("size-[18px]", collapsed && "rotate-180")} aria-hidden />
        </button>
      </div>
    </nav>
  );
}
