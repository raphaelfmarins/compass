"use client";

import { useLocale, useTranslations } from "next-intl";
import { useId, useState, useTransition } from "react";
import { saveAdminLanguage } from "@/app/[locale]/admin/preferences/actions";
import { LanguageOptions } from "@/components/language-options";
import type { Language } from "@/lib/api/types";
import { resolveLocale } from "@/lib/locale";

/** Admin preferences: only the language. Saving applies it and returns to Policy. */
export function AdminPreferences() {
  const t = useTranslations("adminPreferences");
  const tc = useTranslations("common");
  const legend = useId();
  const [language, setLanguage] = useState<Language>(resolveLocale(useLocale()));
  const [failed, setFailed] = useState(false);
  const [pending, startTransition] = useTransition();

  const save = () =>
    startTransition(async () => {
      const result = await saveAdminLanguage(language);
      setFailed(Boolean(result.error));
    });

  return (
    <div className="mx-auto flex w-full max-w-[640px] flex-col gap-6 md:gap-7 md:pt-5">
      <section aria-labelledby={legend} className="flex flex-col gap-2">
        <h2 id={legend} className="pb-2 text-[13px] font-semibold tracking-[0.04em] text-muted-foreground uppercase">
          {t("language")}
        </h2>
        <LanguageOptions value={language} onChange={setLanguage} labelledBy={legend} />
        <span className="text-[13px] text-muted-foreground">{t("note")}</span>
      </section>
      <div className="flex items-center gap-3 max-md:flex-col max-md:items-stretch">
        <button
          type="button"
          onClick={save}
          disabled={pending}
          className="flex h-12 items-center justify-center rounded-xl bg-primary px-6 font-semibold text-primary-foreground disabled:opacity-50"
        >
          {t("save")}
        </button>
        <span role="status" className="text-sm text-removed-foreground">
          {failed ? tc("error") : null}
        </span>
      </div>
    </div>
  );
}
