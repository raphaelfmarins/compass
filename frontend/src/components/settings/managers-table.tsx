import { ChevronLeft, ChevronRight } from "lucide-react";
import Link from "next/link";
import { getLocale, getTranslations } from "next-intl/server";
import type { ManagerPage } from "@/lib/api/types";
import { formatLocation, pageRange } from "@/lib/format";
import { cn } from "@/lib/utils";

const GRID = "grid grid-cols-[1.1fr_1.6fr_1.5fr_90px] items-center gap-3 px-4 py-3";

export async function ManagersTable({ data }: { data: ManagerPage }) {
  const t = await getTranslations("settings.managers");
  const locale = await getLocale();
  const { from, to } = pageRange(data.page, data.size, data.total);
  const hasNext = to < data.total;

  return (
    <div className="overflow-x-auto rounded-xl border bg-card">
      <div role="table" aria-label={t("label")} className="min-w-[640px]">
        <div role="row" className={cn(GRID, "text-[13px] font-semibold text-muted-foreground")}>
          <span role="columnheader">{t("name")}</span>
          <span role="columnheader">{t("email")}</span>
          <span role="columnheader" title={t("locationTip")}>
            {t("location")}
          </span>
          <span role="columnheader">{t("status")}</span>
        </div>
        {data.items.length === 0 && <p className="border-t px-4 py-3 text-sm text-muted-foreground">{t("empty")}</p>}
        {data.items.map((manager) => (
          <div role="row" key={manager.email} className={cn(GRID, "border-t text-sm")}>
            <span role="cell" className="truncate font-medium">
              {manager.name}
            </span>
            <span role="cell" className="truncate text-secondary-foreground">
              {manager.email}
            </span>
            <span role="cell" className="truncate text-secondary-foreground">
              {formatLocation(manager.location, locale) ?? "—"}
            </span>
            <span role="cell">
              <span
                title={manager.status === "INVITED" ? t("invitedTip") : undefined}
                className={cn(
                  "rounded-full px-2 py-0.5 text-xs font-semibold",
                  manager.status === "ACTIVE" ? "bg-accent text-primary" : "bg-muted text-secondary-foreground",
                )}
              >
                {t(manager.status)}
              </span>
            </span>
          </div>
        ))}
        <div className="flex items-center justify-end gap-2 border-t px-4 py-2.5 text-[13px] text-muted-foreground">
          <span>{t("range", { from, to, total: data.total })}</span>
          <PageLink page={data.page - 1} disabled={data.page === 0} label={t("previous")}>
            <ChevronLeft className="size-4" aria-hidden />
          </PageLink>
          <PageLink page={data.page + 1} disabled={!hasNext} label={t("next")}>
            <ChevronRight className="size-4" aria-hidden />
          </PageLink>
        </div>
      </div>
    </div>
  );
}

function PageLink({ page, disabled, label, children }: { page: number; disabled: boolean; label: string; children: React.ReactNode }) {
  const className = "flex size-[30px] items-center justify-center rounded-lg border";
  if (disabled) {
    return (
      <span aria-disabled="true" aria-label={label} className={cn(className, "text-pending")}>
        {children}
      </span>
    );
  }
  return (
    <Link href={`/admin/settings?page=${page}`} aria-label={label} className={cn(className, "border-input text-foreground")}>
      {children}
    </Link>
  );
}
