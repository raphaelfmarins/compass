"use client";

import { ChevronsLeft } from "lucide-react";
import { useTranslations } from "next-intl";
import { NavCollapsedContext } from "@/components/nav-collapsed";
import { cn } from "@/lib/utils";

type Props = { collapsed: boolean; onToggle: () => void; className?: string; children: React.ReactNode };

/** Sidebar footer: the account menu (`children`) with the collapse toggle at its right, stacked when collapsed. */
export function NavFooter({ collapsed, onToggle, className, children }: Props) {
  const t = useTranslations("nav");
  return (
    <div className={cn("mt-auto flex items-center gap-1 border-t", collapsed && "flex-col", className)}>
      <div className="w-full min-w-0 flex-1">
        <NavCollapsedContext value={collapsed}>{children}</NavCollapsedContext>
      </div>
      <button
        type="button"
        onClick={onToggle}
        aria-expanded={!collapsed}
        aria-label={t("toggle")}
        title={t("toggle")}
        className="flex size-9 shrink-0 items-center justify-center rounded-lg text-muted-foreground hover:bg-muted"
      >
        <ChevronsLeft className={cn("size-[18px]", collapsed && "rotate-180")} aria-hidden />
      </button>
    </div>
  );
}
