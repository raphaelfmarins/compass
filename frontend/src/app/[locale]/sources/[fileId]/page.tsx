import { getTranslations } from "next-intl/server";
import { Suspense } from "react";
import { BackLink } from "@/components/manager/back-link";
import { SourceDocumentView, SourceSkeleton } from "@/components/manager/source-document";
import { getSource } from "@/lib/api/manager";
import { notFoundOn404 } from "@/lib/api/not-found";
import { sourcePath, translateToggle } from "@/lib/manager";

type Params = Promise<{ fileId: string }>;
type SearchParams = Promise<{ section?: string | string[]; translate?: string | string[] }>;

/** A cited policy document, opened from a source chip; the cited section is marked and can be translated. */
export default async function SourcePage({ params, searchParams }: { params: Params; searchParams: SearchParams }) {
  const t = await getTranslations("manager.source");
  return (
    <div className="flex min-h-dvh flex-col">
      <header className="sticky top-0 z-10 flex min-h-[60px] items-center border-b bg-card px-2.5 md:px-6">
        <BackLink label={t("back")} />
      </header>
      <main className="mx-auto flex w-full max-w-[720px] flex-col gap-5 px-4 py-6 md:px-8">
        <Suspense fallback={<SourceSkeleton />}>
          <Document params={params} searchParams={searchParams} />
        </Suspense>
      </main>
    </div>
  );
}

async function Document({ params, searchParams }: { params: Params; searchParams: SearchParams }) {
  const [{ fileId }, query] = await Promise.all([params, searchParams]);
  const section = typeof query.section === "string" ? query.section : undefined;
  const translate = query.translate === "true";
  const document = await getSource(fileId, section, translate).catch(notFoundOn404);
  return <SourceDocumentView document={document} translate={translate} toggleHref={translateToggle(sourcePath(fileId, section), translate)} />;
}
