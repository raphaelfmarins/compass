import { Clock } from "lucide-react";
import Link from "next/link";
import { getLocale, getTranslations } from "next-intl/server";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import type { Country, PolicyVersion } from "@/lib/api/types";
import { countryName, formatDate } from "@/lib/format";
import { scheduledDate } from "@/lib/policy";
import { policyHref, type PolicyParams } from "@/lib/policy-url";
import { cn } from "@/lib/utils";

type Props = { countries: Country[]; current: Country; params: PolicyParams; live?: PolicyVersion };

export async function CountryTabs({ countries, current, params, live }: Props) {
  const t = await getTranslations("policy");
  const locale = await getLocale();
  return (
    <nav aria-label={t("country")} className="flex gap-2 overflow-x-auto border-b border-input">
      {countries.map((country) => {
        const pending = scheduledDate(live, country);
        const goesLive = pending && t("goesLive", { date: formatDate(pending, locale) });
        return (
          <Link
            key={country}
            href={policyHref(params, { country, topic: undefined, type: undefined })}
            aria-current={country === current ? "page" : undefined}
            className={cn(
              "-mb-px flex min-h-12 items-center gap-1.5 border-b-3 px-4 text-base whitespace-nowrap",
              country === current
                ? "border-primary font-bold text-accent-foreground"
                : "border-transparent font-medium text-muted-foreground hover:text-foreground",
            )}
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
          </Link>
        );
      })}
    </nav>
  );
}
