import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { Suspense } from "react";
import { AdminNav } from "@/components/admin-nav";
import { PhoneAccount, Session } from "@/components/session";
import { getAccessToken } from "@/lib/auth";
import { ADMIN_PREFERENCES_PATH, MANAGER_HOME, rolesOf } from "@/lib/token";

export const metadata: Metadata = { title: "Compass Admin" };

export default function AdminLayout({ children }: { children: React.ReactNode }) {
  return (
    <div className="flex min-h-dvh">
      <Suspense>
        <AdminGate />
      </Suspense>
      <AdminNav
        session={
          <Suspense>
            <Session preferencesHref={ADMIN_PREFERENCES_PATH} />
          </Suspense>
        }
      />
      <main className="flex min-w-0 max-w-[1200px] flex-1 flex-col gap-7 px-4 pt-5 pb-12 md:px-10">
        <header className="-mt-1.5 -mb-4 flex min-h-11 justify-end md:hidden">
          <Suspense>
            <PhoneAccount preferencesHref={ADMIN_PREFERENCES_PATH} />
          </Suspense>
        </header>
        {children}
      </main>
    </div>
  );
}

/** Managers who are not admins belong in the Manager app. */
async function AdminGate() {
  const roles = rolesOf(await getAccessToken());
  if (!roles.includes("ADMIN") && roles.includes("MANAGER")) redirect(MANAGER_HOME);
  return null;
}
