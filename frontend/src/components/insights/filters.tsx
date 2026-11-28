import { Lock } from "lucide-react";
import Link from "next/link";
import { getLocale, getTranslations } from "next-intl/server";
import { COUNTRIES, type Country } from "@/lib/api/types";
import { countryName } from "@/lib/format";
import { insightsHref, PERIODS, type InsightsParams } from "@/lib/insights";
import { cn } from "@/lib/utils";

const TABS: (Country | undefined)[] = [undefined, ...COUNTRIES];

/** Country tabs and period (desktop), or the period label and segmented country tabs (phone), plus the privacy note. */
export async function InsightsFilters({ params }: { params: InsightsParams }) {
  const t = await getTranslations("insights");
  const locale = await getLocale();
  const label = (country: Country | undefined, style: "long" | "short") =>
    country ? countryName(country, locale, style) : t("allCountries");

  return (
    <>
      <p className="-mb-1 text-[13px] text-muted-foreground md:hidden">{t(`periods.${params.period}.long`)}</p>
      <PrivacyNote className="md:hidden">{t("privacyShort")}</PrivacyNote>
      <nav aria-label={t("country")} className="grid grid-cols-4 rounded-xl bg-track p-1 md:hidden">
        {TABS.map((country) => (
          <Link
            key={country ?? "all"}
            href={insightsHref(params, { country })}
            aria-current={country === params.country ? "page" : undefined}
            className={cn(
              "flex min-h-10 items-center justify-center rounded-[9px] text-sm",
              country === params.country ? "bg-card font-semibold text-foreground" : "font-medium text-secondary-foreground",
            )}
          >
            {label(country, "short")}
          </Link>
        ))}
      </nav>

      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-input max-md:hidden">
        <nav aria-label={t("country")} className="flex flex-wrap gap-2">
          {TABS.map((country) => (
            <Link
              key={country ?? "all"}
              href={insightsHref(params, { country })}
              aria-current={country === params.country ? "page" : undefined}
              className={cn(
                "-mb-px flex min-h-12 items-center border-b-3 px-[18px] text-base whitespace-nowrap",
                country === params.country
                  ? "border-primary font-bold text-accent-foreground"
                  : "border-transparent font-medium text-muted-foreground hover:text-foreground",
              )}
            >
              {label(country, "long")}
            </Link>
          ))}
        </nav>
        <nav aria-label={t("period")} className="mb-1.5 grid grid-cols-4 rounded-xl bg-track p-1">
          {PERIODS.map((period) => (
            <Link
              key={period}
              href={insightsHref(params, { period })}
              title={t(`periods.${period}.long`)}
              aria-current={period === params.period ? "true" : undefined}
              className={cn(
                "flex min-h-9 items-center justify-center rounded-[9px] px-3.5 text-sm",
                period === params.period ? "bg-card font-semibold text-foreground" : "font-medium text-secondary-foreground",
              )}
            >
              {t(`periods.${period}.short`)}
            </Link>
          ))}
        </nav>
      </div>
      <PrivacyNote className="max-md:hidden">{t("privacy")}</PrivacyNote>
    </>
  );
}

function PrivacyNote({ className, children }: { className: string; children: React.ReactNode }) {
  return (
    <p className={cn("flex gap-2 rounded-xl bg-accent px-3.5 py-3 text-sm text-accent-foreground md:px-4", className)}>
      <Lock className="size-[18px] shrink-0" aria-hidden />
      {children}
    </p>
  );
}
