import { Suspense } from "react";
import { AskComposer, Greeting } from "@/components/manager/ask";
import { TopBar } from "@/components/manager/manager-shell";
import { getMe } from "@/lib/api/manager";
import { firstName } from "@/lib/manager";

/** New situation: a greeting and one centered composer. The composer is in the static shell. */
export default function AskPage() {
  return (
    <>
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

async function AskGreeting() {
  const me = await getMe();
  return <Greeting name={firstName(me.name)} />;
}
