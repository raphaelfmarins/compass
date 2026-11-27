import { getTranslations } from "next-intl/server";
import { ManagerGroups } from "@/components/settings/manager-groups";
import { ManagersTable } from "@/components/settings/managers-table";
import { listManagerGroups, listManagers } from "@/lib/api/settings";

const PAGE_SIZE = 20;

type SearchParams = Promise<{ page?: string }>;

export default async function SettingsPage({ searchParams }: { searchParams: SearchParams }) {
  const t = await getTranslations("settings");
  const page = Math.max(0, Number.parseInt((await searchParams).page ?? "0", 10) || 0);
  const [groups, managers] = await Promise.all([listManagerGroups(), listManagers(page, PAGE_SIZE)]);

  return (
    <div className="flex flex-col gap-5 pt-2">
      <h1 className="sr-only">{t("managers.label")}</h1>
      <ManagerGroups groups={groups} />
      <ManagersTable data={managers} />
    </div>
  );
}
