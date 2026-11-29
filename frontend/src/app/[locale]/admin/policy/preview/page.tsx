import { notFound } from "next/navigation";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";
import { PreviewChat } from "@/components/policy/preview-chat";
import { Bone, Skeleton } from "@/components/skeleton";
import { getPolicy, listPreviewLocations } from "@/lib/api/policy";
import type { PolicyVersion } from "@/lib/api/types";
import { policyHref } from "@/lib/policy-url";

type SearchParams = Promise<{ v?: string | string[] }>;

const TIMELINE_KEY: Record<PolicyVersion["status"], "previous" | "live" | "draft"> = {
  PREVIOUS: "previous",
  LIVE: "live",
  ROLLING_OUT: "live",
  DRAFT: "draft",
};

/** 10e Preview, opened from a version card's eye icon. */
export default async function PreviewPage({ searchParams }: { searchParams: SearchParams }) {
  const t = await getTranslations("policy.preview");
  return (
    <>
      <h1 className="font-heading text-[28px] font-bold max-md:hidden">{t("title")}</h1>
      <Suspense
        fallback={
          <Skeleton>
            <Bone className="h-11" />
            <Bone className="h-48" />
          </Skeleton>
        }
      >
        <Preview searchParams={searchParams} />
      </Suspense>
    </>
  );
}

async function Preview({ searchParams }: { searchParams: SearchParams }) {
  const t = await getTranslations("policy.timeline");
  const [{ v }, overview] = await Promise.all([searchParams, getPolicy()]);
  const version = overview.versions.find((item) => item.id === v);
  if (!version) notFound();
  const locations = await listPreviewLocations(version.id);
  return (
    <PreviewChat
      versionId={version.id}
      versionLabel={t(TIMELINE_KEY[version.status])}
      closeHref={policyHref({}, { v: version.id })}
      locations={locations}
    />
  );
}
