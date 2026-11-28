import { getTranslations } from "next-intl/server";
import type { Insights } from "@/lib/api/types";
import { percentOf, signedPercent } from "@/lib/insights";
import { cn } from "@/lib/utils";

/** Situations and the share of each outcome; notes show on desktop only. Hidden counts read "Fewer than 5". */
export async function Kpis({ insights }: { insights: Insights }) {
  const t = await getTranslations("insights");
  const { total, trendPercent, outcomes } = insights;
  const share = (count?: number) => percentOf(count, total) ?? t("hidden");
  const note = (key: "solvedNote" | "hrNote" | "unknownNote", count?: number) =>
    count === undefined ? undefined : t(`kpi.${key}`, { count });

  return (
    <div className="grid grid-cols-2 gap-2.5 md:grid-cols-[repeat(auto-fit,minmax(200px,1fr))] md:gap-4">
      <Kpi
        label={t("kpi.situations")}
        value={total === undefined ? t("hidden") : String(total)}
        hidden={total === undefined}
        note={trendPercent === undefined ? undefined : t("kpi.trend", { trend: signedPercent(trendPercent), span: t(`periods.${insights.period}.span`) })}
        noteClassName="text-primary"
      />
      <Kpi
        label={t("kpi.solved")}
        value={share(outcomes.solvedByManagers)}
        hidden={outcomes.solvedByManagers === undefined}
        valueClassName="text-primary"
        note={note("solvedNote", outcomes.solvedByManagers)}
      />
      <Kpi
        label={t("kpi.hr")}
        value={share(outcomes.broughtToHr)}
        hidden={outcomes.broughtToHr === undefined}
        note={note("hrNote", outcomes.broughtToHr)}
      />
      <Kpi
        label={t("kpi.unknown")}
        value={share(outcomes.notKnown)}
        hidden={outcomes.notKnown === undefined}
        valueClassName="text-gap"
        note={note("unknownNote", outcomes.notKnown)}
      />
    </div>
  );
}

type KpiProps = {
  label: string;
  value: string;
  hidden: boolean;
  note?: string;
  valueClassName?: string;
  noteClassName?: string;
};

function Kpi({ label, value, hidden, note, valueClassName, noteClassName }: KpiProps) {
  return (
    <div className="flex flex-col gap-0.5 rounded-[14px] border bg-card p-3.5 md:gap-1 md:p-[18px]">
      <span className="text-[13px] text-muted-foreground md:text-sm">{label}</span>
      <span
        className={cn(
          "font-heading font-bold tabular-nums",
          hidden ? "text-base text-muted-foreground" : ["text-[26px] md:text-[32px]", valueClassName],
        )}
      >
        {value}
      </span>
      {note && <span className={cn("text-[13px] text-muted-foreground max-md:hidden", noteClassName)}>{note}</span>}
    </div>
  );
}
