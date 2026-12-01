import { TriangleAlert } from "lucide-react";
import Link from "next/link";
import { getTranslations } from "next-intl/server";
import { LinkPending } from "@/components/policy/navigation-pending";
import type { PolicyView } from "@/lib/policy";
import { policyHref, type PolicyParams } from "@/lib/policy-url";
import { cn } from "@/lib/utils";

type Props = {
  views: PolicyView[];
  current: PolicyView;
  counts: Record<PolicyView, number>;
  params: PolicyParams;
  /** Blocked files turn the Files tab red with an alert icon. */
  blockedFiles?: number;
};

export async function ViewTabs({ views, current, counts, params, blockedFiles = 0 }: Props) {
  const t = await getTranslations("policy.views");
  return (
    <nav aria-label={t("label")} className="flex gap-1 overflow-x-auto">
      {views.map((view) => {
        const blocked = view === "files" && blockedFiles > 0;
        return (
          <Link
            key={view}
            href={policyHref(params, { view, country: undefined, topic: undefined, type: undefined })}
            aria-current={view === current ? "page" : undefined}
            title={blocked ? t("filesBlocked", { count: blockedFiles }) : undefined}
            className={cn(
              "-mb-px flex min-h-11 items-center gap-1.5 border-b-2 px-4 text-[15px] whitespace-nowrap",
              view === current ? "border-primary font-semibold text-accent-foreground" : "border-transparent font-medium text-muted-foreground hover:text-foreground",
              blocked && "text-removed-foreground hover:text-removed-foreground",
            )}
          >
            {blocked && <TriangleAlert className="size-3.5" aria-hidden />}
            {t(view, { count: counts[view] })}
            {blocked && <span className="sr-only">{t("blockedSuffix", { count: blockedFiles })}</span>}
            {view !== current && <LinkPending />}
          </Link>
        );
      })}
    </nav>
  );
}
