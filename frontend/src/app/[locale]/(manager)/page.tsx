import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import { Suspense } from "react";
import { AskComposer, Greeting } from "@/components/manager/ask";
import { TopBar } from "@/components/manager/manager-shell";
import { getRoles } from "@/lib/api/client";
import { getMe } from "@/lib/api/manager";
import { APP_COOKIE, landingRedirect } from "@/lib/app-choice";
import { firstName } from "@/lib/manager";

/** New situation: a greeting and one centered composer. The composer is in the static shell. */
export default function AskPage() {
  return (
    <>
      <Suspense>
        <LandingGate />
      </Suspense>
      <TopBar />
      <main className="flex flex-1 items-center justify-center p-4 md:p-10">
        <div className="mb-10 flex w-full max-w-[720px] flex-col gap-5 md:mb-20 md:gap-6">
          <Suspense fallback={<div className="h-8 md:h-[38px]" />}>
            <AskGreeting />
          </Suspense>
          <AskComposer />
        </div>
      </main>
    </>
  );
}

/** Fallback for the proxy's landing redirect (e.g. the API failed there): admins start in Admin unless they chose Manager. */
async function LandingGate() {
  const [roles, cookieStore] = await Promise.all([getRoles(), cookies()]);
  const target = landingRedirect(roles, cookieStore.get(APP_COOKIE)?.value);
  if (target) redirect(target);
  return null;
}

async function AskGreeting() {
  const me = await getMe();
  return <Greeting name={firstName(me.name)} />;
}
