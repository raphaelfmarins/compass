import Link from "next/link";
import { getLocale, getTranslations } from "next-intl/server";
import { Bone, Skeleton } from "@/components/skeleton";
import type { SourceDocument } from "@/lib/api/types";
import { formatDate } from "@/lib/format";

type Props = { document: SourceDocument; translate: boolean; toggleHref: string };

/**
 * A cited policy document: title and version, the sections in their original language with the cited one marked,
 * and an on-demand machine translation of it. Shared by the manager source page and the Admin preview's source view.
 */
export async function SourceDocumentView({ document, translate, toggleHref }: Props) {
  const t = await getTranslations("manager.source");
  const locale = await getLocale();
  const meta = [
    document.versionNumber !== undefined && document.effectiveAt
      ? t("meta", { version: document.versionNumber, date: formatDate(document.effectiveAt, locale) })
      : undefined,
    document.language && t("original", { language: document.language }),
  ].filter(Boolean);

  return (
    <>
      <div className="flex flex-col gap-1">
        <h1 lang={document.language} className="font-heading text-2xl font-bold">
          {document.title}
        </h1>
        {meta.length > 0 && <span className="text-[13px] text-muted-foreground">{meta.join(" · ")}</span>}
      </div>
      <article lang={document.language} className="flex flex-col gap-3 text-[15px] leading-6">
        {document.sections.map((part, index) => (
          <div
            key={index}
            id={part.cited ? "cited" : undefined}
            className={part.cited ? "flex scroll-mt-20 flex-col gap-2 rounded-xl border-l-4 border-[#9fd3c2] bg-accent p-3.5" : undefined}
          >
            {part.cited && (
              <span lang={locale} className="text-xs font-semibold tracking-wider text-accent-foreground uppercase">
                {t("cited")}
              </span>
            )}
            {part.title && <h2 className="font-heading text-lg font-bold">{part.title}</h2>}
            <p className="whitespace-pre-wrap">{part.text}</p>
            {part.cited && document.translation && (
              <p lang={document.translation.language} className="text-sm text-secondary-foreground">
                <span className="text-muted-foreground">{t("machine")}</span>
                {document.translation.text}
              </p>
            )}
            {part.cited && (
              <Link lang={locale} href={toggleHref} replace scroll={false} className="self-start text-sm font-semibold text-primary">
                {translate ? t("hide") : t("show")}
              </Link>
            )}
          </div>
        ))}
      </article>
    </>
  );
}

export function SourceSkeleton() {
  return (
    <Skeleton>
      <Bone className="h-16" />
      <Bone className="h-96" />
    </Skeleton>
  );
}
