export const LOCALES = ["en-US", "pt-BR", "fr-FR"] as const;
export type Locale = (typeof LOCALES)[number];
export const DEFAULT_LOCALE: Locale = "en-US";

/** Cookie holding the manager's language; the proxy serves pages from that locale's hidden root segment. */
export const LOCALE_COOKIE = "compass_locale";

export function isLocale(value: unknown): value is Locale {
  return LOCALES.includes(value as Locale);
}

export function resolveLocale(value: string | undefined): Locale {
  return isLocale(value) ? value : DEFAULT_LOCALE;
}

/** Language names, always in their own language: a chip label and the full name with its region. */
export const LANGUAGE_NAMES: Record<Locale, { short: string; full: string }> = {
  "en-US": { short: "English", full: "English (US)" },
  "pt-BR": { short: "Português", full: "Português (Brasil)" },
  "fr-FR": { short: "Français", full: "Français (France)" },
};

/** Internal path of a public page under its locale segment ("/situations" → "/pt-BR/situations"). */
export function localizedPath(pathname: string, locale: Locale): string {
  return pathname === "/" ? `/${locale}` : `/${locale}${pathname}`;
}
