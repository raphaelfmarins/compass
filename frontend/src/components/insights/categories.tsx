import { getTranslations } from "next-intl/server";
import type { Insights } from "@/lib/api/types";
import { percentOf, shareOfMax } from "@/lib/insights";

/** Situations per category: count and share on desktop, share only on phone. Hidden counts read "Fewer than 5". */
export async function Categories({ insights }: { insights: Insights }) {
  const t = await getTranslations("insights");
  const counts = insights.categories.map((c) => c.count);

  return (
    <section className="flex flex-col gap-3 rounded-[14px] border bg-card p-4 md:p-5">
      <h2 className="text-[13px] font-semibold tracking-[0.04em] text-muted-foreground uppercase md:text-base md:tracking-normal md:text-foreground md:normal-case">
        {t("categories.title")}
      </h2>
      <ul className="flex flex-col gap-3">
        {insights.categories.map(({ category, count }) => {
          const percent = percentOf(count, insights.total);
          return (
            <li key={category} className="flex flex-col gap-1">
              <div className="flex justify-between gap-3 text-sm">
                <span>{t(`categories.${category}`)}</span>
                {count === undefined ? (
                  <span className="text-muted-foreground">{t("hidden")}</span>
                ) : (
                  <span className="text-secondary-foreground tabular-nums">
                    <span className="max-md:hidden">{percent ? t("categories.count", { count, percent }) : count}</span>
                    <span className="md:hidden">{percent ?? count}</span>
                  </span>
                )}
              </div>
              <div className="h-2 rounded bg-muted">
                <div className="h-2 rounded bg-primary" style={{ width: `${shareOfMax(count, counts)}%` }} />
              </div>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
