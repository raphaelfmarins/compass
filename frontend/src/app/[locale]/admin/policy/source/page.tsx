import { notFound } from "next/navigation";
import { getLocale } from "next-intl/server";
import { Suspense } from "react";
import { SourceDocumentView, SourceSkeleton } from "@/components/manager/source-document";
import { notFoundOn404 } from "@/lib/api/not-found";
import { getAdminSource } from "@/lib/api/policy";
import { isLocale } from "@/lib/locale";
import { translateToggle } from "@/lib/manager";
import { adminSourceHref } from "@/lib/policy-url";

type SearchParams = Promise<{ file?: string | string[]; section?: string | string[]; translate?: string | string[] }>;

/** A file cited in the 10e Preview, in the Admin layout (opened in a new tab so the preview is kept). */
export default function AdminSourcePage({ searchParams }: { searchParams: SearchParams }) {
  return (
    <div className="flex w-full max-w-[720px] flex-col gap-5">
      <Suspense fallback={<SourceSkeleton />}>
        <Document searchParams={searchParams} />
      </Suspense>
    </div>
  );
}

async function Document({ searchParams }: { searchParams: SearchParams }) {
  const [query, locale] = await Promise.all([searchParams, getLocale()]);
  if (typeof query.file !== "string") notFound();
  const section = typeof query.section === "string" ? query.section : undefined;
  const translate = query.translate === "true";
  const document = await getAdminSource(query.file, isLocale(locale) ? locale : "en-US", section, translate).catch(notFoundOn404);
  return (
    <SourceDocumentView document={document} translate={translate} toggleHref={translateToggle(adminSourceHref(query.file, section), translate)} />
  );
}
