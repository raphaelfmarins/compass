import { getTranslations } from "next-intl/server";
import { Suspense } from "react";
import { AllSituations } from "@/components/manager/all-situations";
import { TopBar } from "@/components/manager/manager-shell";
import { Bone, Skeleton } from "@/components/skeleton";
import { listSituations } from "@/lib/api/manager";
import { parseSituationsQuery, type SituationsQuery } from "@/lib/situations-query";

type SearchParams = Promise<SituationsQuery>;

/** Static shell (title); the list streams in. The route tab is in the URL, so it survives reloads and back. */
export default async function AllSituationsPage({ searchParams }: { searchParams: SearchParams }) {
  const t = await getTranslations("manager");
  return (
    <>
      <TopBar>
        <span className="text-base font-semibold">{t("nav.all")}</span>
      </TopBar>
      <main className="mx-auto flex w-full max-w-[960px] flex-col gap-5 px-4 py-4 md:px-10 md:py-8">
        <h1 className="font-heading text-[28px] font-bold max-md:sr-only">{t("all.title")}</h1>
        <Suspense fallback={<ListSkeleton />}>
          <List searchParams={searchParams} />
        </Suspense>
      </main>
    </>
  );
}

async function List({ searchParams }: { searchParams: SearchParams }) {
  const { route } = parseSituationsQuery(await searchParams);
  const page = await listSituations(route);
  return <AllSituations key={route ?? "all"} page={page} route={route} />;
}

function ListSkeleton() {
  return (
    <Skeleton>
      <Bone className="h-12" />
      <Bone className="h-11" />
      <Bone className="h-64" />
    </Skeleton>
  );
}
