import { Info } from "lucide-react";
import { getTranslations } from "next-intl/server";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import type { Gap } from "@/lib/api/types";

const MAX_GAPS = 3;

/** Desktop: the most asked uncovered questions; each explains itself in a tooltip. No actions. */
export async function GapsToClose({ gaps }: { gaps: Gap[] }) {
  const t = await getTranslations("insights");
  return (
    <section className="flex min-w-0 flex-[2_1_300px] flex-col gap-3 rounded-[14px] bg-gap-soft p-5 text-gap-foreground">
      <h2 className="text-base font-semibold">{t("gaps.title")}</h2>
      <p className="text-sm">{t("gaps.description")}</p>
      {gaps.length === 0 ? (
        <p className="border-t border-gap-line pt-2.5 text-sm">{t("gaps.empty")}</p>
      ) : (
        <ul className="flex flex-col">
          {gaps.slice(0, MAX_GAPS).map((gap) => {
            const category = t(`categories.${gap.category}`);
            return (
              <li key={gap.title}>
                <Tooltip>
                  <TooltipTrigger asChild>
                    <button
                      type="button"
                      aria-label={t("gaps.item", { name: gap.title, category, count: gap.count })}
                      className="flex w-full cursor-default items-center gap-3 border-t border-gap-line py-2.5 text-left"
                    >
                      <span className="flex min-w-0 flex-auto flex-col items-start gap-1">
                        <span className="text-sm">{gap.title}</span>
                        <CategoryChip>{category}</CategoryChip>
                      </span>
                      <span className="text-sm font-semibold tabular-nums">{gap.count}</span>
                      <Info className="size-4 shrink-0 text-gap" aria-hidden />
                    </button>
                  </TooltipTrigger>
                  <TooltipContent side="bottom" align="end" className="flex w-[300px] flex-col gap-2 px-3.5 py-3 text-[13px] leading-[18px]">
                    <Detail label={t("gaps.diagnosis")}>{gap.diagnosis}</Detail>
                    <Detail label={t("gaps.impact")}>{gap.impact}</Detail>
                    <Detail label={t("gaps.action")}>{gap.suggestedAction}</Detail>
                  </TooltipContent>
                </Tooltip>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}

/** Phone: the single most asked gap with its suggested action. */
export async function BiggestGap({ gap }: { gap?: Gap }) {
  const t = await getTranslations("insights");
  return (
    <section className="flex flex-col gap-1.5 rounded-[14px] bg-gap-soft p-4 text-gap-foreground">
      <h2 className="text-[13px] font-semibold tracking-[0.04em] text-gap uppercase">{t("gaps.biggest")}</h2>
      {gap ? (
        <>
          <p className="text-[15px] leading-[22px]">{t("gaps.biggestSummary", { name: gap.title, count: gap.count })}</p>
          <span className="self-start">
            <CategoryChip>{t(`categories.${gap.category}`)}</CategoryChip>
          </span>
          <p className="text-sm">{gap.suggestedAction}</p>
        </>
      ) : (
        <p className="text-sm">{t("gaps.empty")}</p>
      )}
    </section>
  );
}

function CategoryChip({ children }: { children: React.ReactNode }) {
  return <span className="rounded-[10px] bg-gap-chip px-2 py-px text-xs font-medium text-gap-chip-foreground">{children}</span>;
}

function Detail({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <span>
      <span className="block text-[11px] font-semibold text-[#B9C4BD] uppercase">{label}</span>
      {children}
    </span>
  );
}
