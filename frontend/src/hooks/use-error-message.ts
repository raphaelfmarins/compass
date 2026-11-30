import { useTranslations } from "next-intl";

/** Copy for an API problem code (ActionResult.error); codes without their own message get the generic one. */
export function useErrorMessage() {
  const t = useTranslations("errors");
  const tc = useTranslations("common");
  return (code: string) => (t.has(code) ? t(code) : tc("error"));
}
