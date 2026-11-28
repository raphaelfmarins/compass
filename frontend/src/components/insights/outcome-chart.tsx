import { getTranslations } from "next-intl/server";
import type { Insights } from "@/lib/api/types";
import { chart } from "@/lib/insights";
import { cn } from "@/lib/utils";

/** Stacked weekly bars by outcome (desktop). Hidden counts have no height. */
export async function OutcomeChart({ weeks }: { weeks: Insights["weeks"] }) {
  const t = await getTranslations("insights.chart");
  const { bars, showTotals } = chart(weeks);
  const gap = bars.length <= 12 ? "gap-3.5" : bars.length <= 26 ? "gap-1" : "gap-0.5";

  return (
    <section className="flex min-w-0 flex-[3_1_420px] flex-col gap-4 rounded-[14px] border bg-card p-5">
      <div className="flex flex-wrap justify-between gap-3">
        <h2 className="text-base font-semibold">{t("title")}</h2>
        <div className="flex flex-wrap gap-3.5 text-[13px] text-secondary-foreground">
          <Legend className="bg-primary">{t("solved")}</Legend>
          <Legend className="bg-chart-hr">{t("hr")}</Legend>
          <Legend className="bg-chart-unknown">{t("unknown")}</Legend>
        </div>
      </div>
      <ol
        className={cn(
          "flex h-60 items-end border-b pb-1 [background-image:linear-gradient(var(--muted)_1px,transparent_1px)] [background-size:100%_60px]",
          gap,
        )}
      >
        {bars.map((bar, index) => {
          const week = weeks[index].week;
          return (
            <li
              key={week}
              aria-label={bar.total === undefined ? t("weekHidden", { week }) : t("week", { week, total: bar.total })}
              className="flex flex-1 flex-col items-center gap-1.5"
            >
              {showTotals && <span className="text-xs text-secondary-foreground tabular-nums">{bar.total ?? ""}</span>}
              <div className="flex w-full max-w-11 flex-col overflow-hidden rounded-t">
                <div className="bg-chart-unknown" style={{ height: bar.heights.unknown }} />
                <div className="bg-chart-hr" style={{ height: bar.heights.hr }} />
                <div className="bg-primary" style={{ height: bar.heights.solved }} />
              </div>
            </li>
          );
        })}
      </ol>
      <div aria-hidden className={cn("-mt-2 flex", gap)}>
        {bars.map((bar, index) => (
          <span key={weeks[index].week} className="flex-1 text-center text-xs whitespace-nowrap text-muted-foreground">
            {bar.label}
          </span>
        ))}
      </div>
    </section>
  );
}

function Legend({ className, children }: { className: string; children: React.ReactNode }) {
  return (
    <span className="flex items-center gap-1.5">
      <span className={cn("size-2.5 rounded-[2px]", className)} />
      {children}
    </span>
  );
}
