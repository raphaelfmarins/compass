import { notFound } from "next/navigation";
import { Suspense } from "react";
import { SituationView } from "@/components/manager/situation-view";
import { Bone, Skeleton } from "@/components/skeleton";
import { ApiError } from "@/lib/api/client";
import { getSituation } from "@/lib/api/manager";

type Params = Promise<{ id: string }>;

export default function SituationPage({ params }: { params: Params }) {
  return (
    <Suspense fallback={<SituationSkeleton />}>
      <Situation params={params} />
    </Suspense>
  );
}

async function Situation({ params }: { params: Params }) {
  const { id } = await params;
  const situation = await getSituation(id).catch((error: unknown) => {
    if (error instanceof ApiError && (error.status === 404 || error.status === 400)) notFound();
    throw error;
  });
  return <SituationView key={id} situation={situation} />;
}

function SituationSkeleton() {
  return (
    <Skeleton>
      <Bone className="h-[67px] rounded-none" />
      <div className="mx-auto flex w-full max-w-[760px] flex-col gap-4 px-4 md:px-8">
        <Bone className="h-12 w-2/3 self-end" />
        <Bone className="h-48" />
      </div>
    </Skeleton>
  );
}
