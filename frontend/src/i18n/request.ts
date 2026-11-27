import { getRequestConfig } from "next-intl/server";

/** Only en-US ships now; pt-BR and fr-FR are added as messages/<locale>.json and listed here. */
export const LOCALES = ["en-US"] as const;
export const DEFAULT_LOCALE = "en-US";

export default getRequestConfig(async () => {
  const locale = DEFAULT_LOCALE;
  return {
    locale,
    timeZone: "UTC",
    messages: (await import(`../../messages/${locale}.json`)).default,
  };
});
