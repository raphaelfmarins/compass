"use client";

import { Upload } from "lucide-react";
import { useTranslations } from "next-intl";
import { useState } from "react";
import { AddFilesButton } from "./add-files-drawer";

/** First access, no policy yet: one drop area whose files go to the Add files drawer. */
export function FirstAccess({ blocked }: { blocked: boolean }) {
  const t = useTranslations("policy.firstAccess");
  const [dropped, setDropped] = useState<File[]>();

  return (
    <section
      aria-labelledby="first-access-title"
      onDragOver={(event) => event.preventDefault()}
      onDrop={(event) => {
        event.preventDefault();
        if (!blocked && event.dataTransfer.files.length > 0) setDropped(Array.from(event.dataTransfer.files));
      }}
      className="flex min-h-[360px] flex-col items-center justify-center gap-3.5 rounded-2xl border-2 border-dashed bg-card px-6 py-12 text-center"
    >
      <span aria-hidden className="flex size-14 items-center justify-center rounded-full bg-accent text-primary">
        <Upload className="size-6" />
      </span>
      <h2 id="first-access-title" className="font-heading text-[22px] font-bold">
        {t("title")}
      </h2>
      <p className="max-w-[440px] text-[15px] leading-[22px] text-muted-foreground">
        {t("description")} <span className="hidden sm:inline">{t("drop")}</span>
      </p>
      <AddFilesButton files={[]} blocked={blocked} dropped={dropped} />
      <span className="text-[13px] text-muted-foreground">{t("formats")}</span>
    </section>
  );
}
