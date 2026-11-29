import { Suspense } from "react";
import { Welcome } from "@/components/manager/welcome";
import { Bone, Skeleton } from "@/components/skeleton";
import { getMe, listLocations } from "@/lib/api/manager";

/** First access (no language or location yet). Outside the Manager app frame. */
export default function WelcomePage() {
  return (
    <main className="flex min-h-dvh items-start justify-center px-4 py-10 md:px-6 md:py-16">
      <Suspense
        fallback={
          <Skeleton>
            <Bone className="h-[520px] w-[min(560px,calc(100vw-2rem))]" />
          </Skeleton>
        }
      >
        <WelcomeData />
      </Suspense>
    </main>
  );
}

async function WelcomeData() {
  const [me, locations] = await Promise.all([getMe(), listLocations()]);
  return <Welcome me={me} locations={locations} />;
}
