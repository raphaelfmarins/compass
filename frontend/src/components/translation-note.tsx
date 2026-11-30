"use client";

import { useTranslations } from "next-intl";
import { useState } from "react";

/**
 * Under a machine-translated text: "Translated from Portuguese · Show original", revealing the original below on
 * click. [from] is the original's language code (en, pt, fr).
 */
export function TranslationNote({ from, original }: { from: string; original: string }) {
  const t = useTranslations("common");
  const [open, setOpen] = useState(false);
  return (
    <div className="flex flex-col gap-1">
      <span className="flex flex-wrap items-center gap-1.5 text-xs text-muted-foreground">
        {t("translatedFrom", { from })}
        <span aria-hidden>·</span>
        <button
          type="button"
          aria-expanded={open}
          onClick={() => setOpen(!open)}
          className="min-h-7 text-xs font-semibold text-primary hover:underline"
        >
          {t(open ? "hideOriginal" : "showOriginal")}
        </button>
      </span>
      {open && (
        <p lang={from} className="rounded-lg bg-background px-2.5 py-2 text-sm leading-5 whitespace-pre-wrap text-secondary-foreground">
          {original}
        </p>
      )}
    </div>
  );
}
