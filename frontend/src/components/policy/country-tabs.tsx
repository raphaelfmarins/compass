import { Clock } from "lucide-react";
import Link from "next/link";
import { getLocale, getTranslations } from "next-intl/server";
import { LinkPending } from "@/components/policy/navigation-pending";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import type { Country, PolicyVersion } from "@/lib/api/types";
import { countryName, formatDate } from "@/lib/format";
import { scheduledDate } from "@/lib/policy";
import { ALL_COUNTRIES, policyHref, type PolicyParams } from "@/lib/policy-url";
import { cn } from "@/lib/utils";

type Props = {
  countries: Country[];
  /** Undefined selects the "All" tab. */
  current?: Country;
  params: PolicyParams;
  live?: PolicyVersion;
  /** "files" filters by dropping the country; "rules" and "changes" select every country explicitly. */
  all?: "files" | "rules" | "changes";
  /** With counts, every tab shows its count. */
  counts?: Partial<Record<Country, number>>;
  allCount?: number;
  /** Shown right-aligned on the tabs row, e.g. Add files. */
  action?: React.ReactNode;
};

export async function CountryTabs({ countries, current, params, live, all, counts, allCount, action }: Props) {
  const t = await getTranslations("policy");
  const locale = await getLocale();
  return (
    <div className="flex flex-wrap items-center justify-between gap-3 border-b border-input">
      <nav aria-label={t("country")} className="flex gap-2 overflow-x-auto">
        {all && (
          <Tab
            href={policyHref(params, { country: all === "files" ? undefined : ALL_COUNTRIES, topic: undefined })}
            active={!current}
            count={allCount}
          >
            {t("allCountries")}
          </Tab>
        )}
        {countries.map((country) => {
          const pending = scheduledDate(live, country);
          const goesLive = pending && t("goesLive", { date: formatDate(pending, locale) });
          return (
            <Tab
              key={country}
              href={policyHref(params, { country, topic: undefined, type: undefined })}
              active={country === current}
              count={counts?.[country]}
            >
              {countryName(country, locale)}
              {goesLive && (
                <Tooltip>
                  <TooltipTrigger asChild>
                    <span className="inline-flex text-draft-foreground">
                      <Clock className="size-3.5" aria-hidden />
                      <span className="sr-only">{goesLive}</span>
                    </span>
                  </TooltipTrigger>
                  <TooltipContent>{goesLive}</TooltipContent>
                </Tooltip>
              )}
            </Tab>
          );
        })}
      </nav>
      {action && <div className="mb-1.5 shrink-0">{action}</div>}
    </div>
  );
}

function Tab({ href, active, count, children }: { href: string; active: boolean; count?: number; children: React.ReactNode }) {
  return (
    <Link
      href={href}
      aria-current={active ? "page" : undefined}
      className={cn(
        "-mb-px flex min-h-12 items-center gap-1.5 border-b-3 px-4 text-base whitespace-nowrap",
        active ? "border-primary font-bold text-accent-foreground" : "border-transparent font-medium text-muted-foreground hover:text-foreground",
      )}
    >
      {children}
      {count !== undefined && (
        <span className={cn("rounded-lg px-1.5 text-xs font-semibold text-secondary-foreground", active ? "bg-accent" : "bg-muted")}>
          {count}
        </span>
      )}
      {!active && <LinkPending />}
    </Link>
  );
}
