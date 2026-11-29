"use client";

import { useTranslations } from "next-intl";
import { useState } from "react";
import type { Rule } from "@/lib/api/types";

type Translation = NonNullable<Rule["translation"]>;

/** "Translated from Portuguese · Show original", revealing the original text below on click. */
export function RuleTranslation({ translation, original }: { translation: Translation; original: string }) {
  const t = useTranslations("policy.rules");
  const [open, setOpen] = useState(false);
  return (
    <div className="flex flex-col gap-1">
      <span className="flex flex-wrap items-center gap-1.5 text-xs text-muted-foreground">
        {t("translatedFrom", { from: translation.from })}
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
        <p lang={translation.from} className="rounded-lg bg-background px-2.5 py-2 text-sm leading-5 text-secondary-foreground">
          {original}
        </p>
      )}
    </div>
  );
}
