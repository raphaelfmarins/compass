import Link from "next/link";
import { notFound } from "next/navigation";
import { getLocale, getTranslations } from "next-intl/server";
import { Suspense } from "react";
import { BackLink } from "@/components/manager/back-link";
import { Bone, Skeleton } from "@/components/skeleton";
import { ApiError } from "@/lib/api/client";
import { getSource } from "@/lib/api/manager";
import { formatDate } from "@/lib/format";
import { sourcePath } from "@/lib/manager";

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
        <Suspense
          fallback={
            <Skeleton>
              <Bone className="h-16" />
              <Bone className="h-96" />
            </Skeleton>
          }
        >
          <Document params={params} searchParams={searchParams} />
        </Suspense>
      </main>
    </div>
  );
}

async function Document({ params, searchParams }: { params: Params; searchParams: SearchParams }) {
  const t = await getTranslations("manager.source");
  const locale = await getLocale();
  const { fileId } = await params;
  const query = await searchParams;
  const section = typeof query.section === "string" ? query.section : undefined;
  const translate = query.translate === "true";
  const document = await getSource(fileId, section, translate).catch((error: unknown) => {
    if (error instanceof ApiError && (error.status === 404 || error.status === 400)) notFound();
    throw error;
  });
  const toggle = `${sourcePath(fileId, section)}${translate ? "" : `${section ? "&" : "?"}translate=true`}`;

  return (
    <>
      <div className="flex flex-col gap-1">
        <h1 className="font-heading text-2xl font-bold">{document.fileName}</h1>
        {document.versionNumber !== undefined && document.effectiveAt && (
          <span className="text-[13px] text-muted-foreground">
            {t("meta", { version: document.versionNumber, date: formatDate(document.effectiveAt, locale) })}
          </span>
        )}
      </div>
      <article className="flex flex-col gap-3 text-[15px] leading-6">
        {document.sections.map((part, index) => (
          <div
            key={index}
            id={part.cited ? "cited" : undefined}
            className={part.cited ? "flex scroll-mt-20 flex-col gap-2 rounded-xl border-l-4 border-[#9fd3c2] bg-accent p-3.5" : undefined}
          >
            {part.cited && <span className="text-xs font-semibold tracking-wider text-accent-foreground uppercase">{t("cited")}</span>}
            {part.title && <h2 className="font-heading text-lg font-bold">{part.title}</h2>}
            <p className="whitespace-pre-wrap">{part.text}</p>
            {part.cited && document.translation && (
              <p lang={document.translation.language} className="text-sm text-secondary-foreground">
                <span className="text-muted-foreground">{t("machine")}</span>
                {document.translation.text}
              </p>
            )}
            {part.cited && (
              <Link href={toggle} replace scroll={false} className="self-start text-sm font-semibold text-primary">
                {translate ? t("hide") : t("show")}
              </Link>
            )}
          </div>
        ))}
      </article>
    </>
  );
}
