import { getTranslations } from "next-intl/server";
import { Suspense } from "react";
import { ManagerGroups } from "@/components/settings/manager-groups";
import { ManagersTable } from "@/components/settings/managers-table";
import { Bone, Skeleton } from "@/components/skeleton";
import { listManagerGroups, listManagers } from "@/lib/api/settings";

const PAGE_SIZE = 20;

type SearchParams = Promise<{ page?: string }>;

/** Static shell; groups and managers stream independently. */
export default async function SettingsPage({ searchParams }: { searchParams: SearchParams }) {
  const t = await getTranslations("settings");
  return (
    <div className="flex flex-col gap-5 pt-2">
      <h1 className="sr-only">{t("managers.label")}</h1>
      <Suspense
        fallback={
          <Skeleton>
            <Bone className="h-5 w-40" />
            <Bone className="h-8" />
          </Skeleton>
        }
      >
        <GroupsSection />
      </Suspense>
      <Suspense
        fallback={
          <Skeleton>
            <Bone className="h-[560px]" />
          </Skeleton>
        }
      >
        <ManagersSection searchParams={searchParams} />
      </Suspense>
    </div>
  );
}

async function GroupsSection() {
  return <ManagerGroups groups={await listManagerGroups()} />;
}

async function ManagersSection({ searchParams }: { searchParams: SearchParams }) {
  const page = Math.max(0, Number.parseInt((await searchParams).page ?? "0", 10) || 0);
  return <ManagersTable data={await listManagers(page, PAGE_SIZE)} />;
}
