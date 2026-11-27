import { Clock } from "lucide-react";
import Link from "next/link";
import { getLocale, getTranslations } from "next-intl/server";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import type { Country, PolicyVersion } from "@/lib/api/types";
import { countryName, formatDate } from "@/lib/format";
import { scheduledDate } from "@/lib/policy";
import { policyHref, type PolicyParams } from "@/lib/policy-url";
import { cn } from "@/lib/utils";

type Props = {
  countries: Country[];
  current?: Country;
  params: PolicyParams;
  live?: PolicyVersion;
  /** With counts, an "All" tab comes first and every tab shows its count. */
  counts?: Partial<Record<Country, number>>;
  allCount?: number;
};

export async function CountryTabs({ countries, current, params, live, counts, allCount }: Props) {
  const t = await getTranslations("policy");
  const locale = await getLocale();
  return (
    <nav aria-label={t("country")} className="flex gap-2 overflow-x-auto border-b border-input">
      {counts && (
        <Tab href={policyHref(params, { country: undefined })} active={!current} count={allCount}>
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
    </Link>
  );
}
