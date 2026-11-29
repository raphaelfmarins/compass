"use client";

import { useRouter } from "next/navigation";
import { useLocale } from "next-intl";
import { useEffect } from "react";
import { setLanguage } from "@/app/[locale]/(manager)/actions";
import type { Language } from "@/lib/api/types";

/** On a new device the language cookie is missing: set it from the profile once and re-render in that language. */
export function LocaleSync({ language }: { language?: Language }) {
  const locale = useLocale();
  const router = useRouter();
  useEffect(() => {
    if (language && language !== locale) void setLanguage(language).then(() => router.refresh());
  }, [language, locale, router]);
  return null;
}
