import { getLocale, getTranslations } from "next-intl/server";
import { Suspense } from "react";
import { Categories } from "@/components/insights/categories";
import { InsightsFilters } from "@/components/insights/filters";
import { BiggestGap, GapsToClose } from "@/components/insights/gaps";
import { Kpis } from "@/components/insights/kpis";
import { OutcomeChart } from "@/components/insights/outcome-chart";
import { Bone, Skeleton } from "@/components/skeleton";
import { getInsights } from "@/lib/api/insights";
import { parseInsightsQuery, type InsightsQuery } from "@/lib/insights";
import { isLocale } from "@/lib/locale";

type SearchParams = Promise<InsightsQuery>;

/** Static shell; filters and data stream in. Country and period filter the whole page. */
export default async function InsightsPage({ searchParams }: { searchParams: SearchParams }) {
  const t = await getTranslations("insights");
  return (
    <div className="flex flex-col gap-4 md:gap-6">
      <h1 className="sr-only">{t("title")}</h1>
      <Suspense
        fallback={
          <Skeleton>
            <Bone className="h-[52px]" />
          </Skeleton>
        }
      >
        <Filters searchParams={searchParams} />
      </Suspense>
      <Suspense fallback={<BodySkeleton />}>
        <Body searchParams={searchParams} />
      </Suspense>
    </div>
  );
}

async function Filters({ searchParams }: { searchParams: SearchParams }) {
  return <InsightsFilters params={parseInsightsQuery(await searchParams)} />;
}

async function Body({ searchParams }: { searchParams: SearchParams }) {
  const { country, period } = parseInsightsQuery(await searchParams);
  const locale = await getLocale();
  const insights = await getInsights(country, period, isLocale(locale) ? locale : undefined);
  return (
    <div data-insights={country ?? "all"} className="flex flex-col gap-4 md:gap-6">
      <Kpis insights={insights} />
      <div className="flex flex-wrap gap-4 max-md:hidden">
        <OutcomeChart weeks={insights.weeks} />
        <GapsToClose gaps={insights.gaps} />
      </div>
      <Categories insights={insights} />
      <div className="md:hidden">
        <BiggestGap gap={insights.gaps[0]} />
      </div>
    </div>
  );
}

function BodySkeleton() {
  return (
    <Skeleton>
      <div className="grid grid-cols-2 gap-2.5 md:grid-cols-4 md:gap-4">
        <Bone className="h-24" />
        <Bone className="h-24" />
        <Bone className="h-24" />
        <Bone className="h-24" />
      </div>
      <div className="flex flex-wrap gap-4 max-md:hidden">
        <Bone className="h-[340px] flex-[3_1_420px]" />
        <Bone className="h-[340px] flex-[2_1_300px]" />
      </div>
      <Bone className="h-80" />
    </Skeleton>
  );
}
