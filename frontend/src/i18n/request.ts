import { locale as rootLocale } from "next/root-params";
import { getRequestConfig } from "next-intl/server";
import { DEFAULT_LOCALE, resolveLocale } from "@/lib/locale";

/**
 * The locale is the hidden root segment the proxy rewrites to from the manager's language cookie, so pages keep
 * their static shells. pt-BR and fr-FR translate every message (see messages.test.ts); en-US stays underneath as a
 * fallback.
 */
export default getRequestConfig(async () => {
  const locale = resolveLocale(await rootLocale());
  const fallback = (await import(`../../messages/${DEFAULT_LOCALE}.json`)).default;
  const messages =
    locale === DEFAULT_LOCALE ? fallback : { ...fallback, ...(await import(`../../messages/${locale}.json`)).default };
  return { locale, timeZone: "UTC", messages };
});
