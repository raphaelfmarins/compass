import Link from "next/link";
import { getTranslations } from "next-intl/server";
import type { PolicyView } from "@/lib/policy";
import { policyHref, type PolicyParams } from "@/lib/policy-url";
import { cn } from "@/lib/utils";

type Props = { views: PolicyView[]; current: PolicyView; counts: Record<PolicyView, number>; params: PolicyParams };

export async function ViewTabs({ views, current, counts, params }: Props) {
  const t = await getTranslations("policy.views");
  return (
    <nav aria-label={t("label")} className="flex gap-1 overflow-x-auto">
      {views.map((view) => (
        <Link
          key={view}
          href={policyHref(params, { view, topic: undefined, type: undefined })}
          aria-current={view === current ? "page" : undefined}
          className={cn(
            "-mb-px flex min-h-11 items-center border-b-2 px-4 text-[15px] whitespace-nowrap",
            view === current
              ? "border-primary font-semibold text-accent-foreground"
              : "border-transparent font-medium text-muted-foreground hover:text-foreground",
          )}
        >
          {t(view, { count: counts[view] })}
        </Link>
      ))}
    </nav>
  );
}
