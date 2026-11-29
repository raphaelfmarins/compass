import { getTranslations } from "next-intl/server";
import { Suspense } from "react";
import { TopBar } from "@/components/manager/manager-shell";
import { PreferencesForm } from "@/components/manager/preferences-form";
import { Bone, Skeleton } from "@/components/skeleton";
import { getMe, listLocations } from "@/lib/api/manager";

export default async function PreferencesPage() {
  const t = await getTranslations("manager.preferences");
  return (
    <>
      <TopBar>
        <span className="text-base font-semibold">{t("title")}</span>
      </TopBar>
      <main className="flex w-full flex-col gap-6 px-4 py-5 md:px-10 md:py-8">
        <h1 className="font-heading text-[28px] font-bold max-md:hidden">{t("title")}</h1>
        <Suspense
          fallback={
            <Skeleton>
              <Bone className="h-[480px] max-w-[560px]" />
            </Skeleton>
          }
        >
          <Preferences />
        </Suspense>
      </main>
    </>
  );
}

async function Preferences() {
  const [me, locations] = await Promise.all([getMe(), listLocations()]);
  return <PreferencesForm me={me} locations={locations} />;
}
