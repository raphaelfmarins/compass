import { Suspense } from "react";
import { NavigationPendingProvider, PendingContent } from "@/components/policy/navigation-pending";
import { Bone, Skeleton } from "@/components/skeleton";
import { PolicyBody, PolicyHeader, type SearchParams } from "./sections";

/**
 * Static shell; each data section streams into its own Suspense boundary. A version, tab or topic link keeps the header
 * (the clicked card spins) and shows the body's skeleton until the new content is ready.
 */
export default function PolicyPage({ searchParams }: { searchParams: SearchParams }) {
  return (
    <NavigationPendingProvider>
      <Suspense fallback={<HeaderSkeleton />}>
        <PolicyHeader searchParams={searchParams} />
      </Suspense>
      <PendingContent fallback={<BodySkeleton />}>
        <Suspense fallback={<BodySkeleton />}>
          <PolicyBody searchParams={searchParams} />
        </Suspense>
      </PendingContent>
    </NavigationPendingProvider>
  );
}

function HeaderSkeleton() {
  return (
    <Skeleton>
      <div className="flex flex-wrap gap-2">
        <Bone className="h-16 flex-[1_1_180px]" />
        <Bone className="h-16 flex-[1_1_180px]" />
        <Bone className="h-16 flex-[1_1_180px]" />
      </div>
      <Bone className="h-11" />
      <Bone className="h-12" />
    </Skeleton>
  );
}

function BodySkeleton() {
  return (
    <Skeleton>
      <div className="flex flex-wrap items-start gap-6">
        <Bone className="h-64 min-w-[200px] flex-[0_1_230px]" />
        <Bone className="h-96 flex-[1_1_480px]" />
      </div>
    </Skeleton>
  );
}
