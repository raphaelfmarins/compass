import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import { Suspense } from "react";
import { LocaleSync } from "@/components/manager/locale-sync";
import { ManagerShell } from "@/components/manager/manager-shell";
import { Recents } from "@/components/manager/recents";
import { DrawerAccount, Session } from "@/components/session";
import { Bone, Skeleton } from "@/components/skeleton";
import { getRoles } from "@/lib/api/client";
import { getMe, listSituations } from "@/lib/api/manager";
import { APP_COOKIE, landingRedirect } from "@/lib/app-choice";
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

/**
 * First access: a manager without language and location goes to Welcome. A user with both roles who has not chosen
 * Manager this session starts in Admin instead, so the landing redirect wins over Welcome whichever streams first.
 */
async function ProfileGate() {
  const [me, roles, cookieStore] = await Promise.all([getMe(), getRoles(), cookies()]);
  if (!me.onboarded) redirect(landingRedirect(roles, cookieStore.get(APP_COOKIE)?.value) ?? WELCOME_PATH);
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
