import { redirect } from "next/navigation";
import { Suspense } from "react";
import { LocaleSync } from "@/components/manager/locale-sync";
import { ManagerShell } from "@/components/manager/manager-shell";
import { Recents } from "@/components/manager/recents";
import { DrawerAccount, Session } from "@/components/session";
import { Bone, Skeleton } from "@/components/skeleton";
import { getMe, listSituations } from "@/lib/api/manager";
import { PREFERENCES_PATH, WELCOME_PATH } from "@/lib/manager";

/** Manager app frame; the static shell renders at once, recents and the session stream in. */
export default function ManagerLayout({ children }: { children: React.ReactNode }) {
  const recents = (
    <Suspense fallback={<RecentsSkeleton />}>
      <RecentsData />
    </Suspense>
  );
  return (
    <ManagerShell
      recents={recents}
      session={
        <Suspense>
          <Session app="manager" preferencesHref={PREFERENCES_PATH} />
        </Suspense>
      }
      drawerAccount={
        <Suspense>
          <DrawerAccount app="manager" preferencesHref={PREFERENCES_PATH} />
        </Suspense>
      }
    >
      <Suspense>
        <ProfileGate />
      </Suspense>
      {children}
    </ManagerShell>
  );
}

async function RecentsData() {
  const page = await listSituations();
  return <Recents situations={page.items} />;
}

/** First access: a manager without language and location goes to Welcome. */
async function ProfileGate() {
  const me = await getMe();
  if (!me.onboarded) redirect(WELCOME_PATH);
  return <LocaleSync language={me.language} />;
}

function RecentsSkeleton() {
  return (
    <Skeleton>
      <div className="flex flex-col gap-1.5 px-2.5">
        <Bone className="h-7" />
        <Bone className="h-7" />
      </div>
    </Skeleton>
  );
}
