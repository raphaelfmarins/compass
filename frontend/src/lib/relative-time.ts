const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;
const TIME_ZONE = "UTC";

const capitalize = (text: string, locale: string) => text.charAt(0).toLocaleUpperCase(locale) + text.slice(1);

/** English reads best narrow ("2h ago"); other locales' narrow forms are cryptic ("-2 h"), so they use short. */
const styleFor = (locale: string): Intl.RelativeTimeFormatStyle => (locale.startsWith("en") ? "narrow" : "short");

const dayNumber = (time: number) => Math.floor(time / DAY);

/** Last activity as the lists show it: "Now", "2h ago", "Yesterday", "Mon", then "Nov 12". */
export function relativeTime(iso: string, now: number, locale: string): string {
  const time = Date.parse(iso);
  const elapsed = Math.max(0, now - time);
  const relative = new Intl.RelativeTimeFormat(locale, { style: styleFor(locale), numeric: "auto" });
  const days = dayNumber(now) - dayNumber(time);

  if (elapsed < MINUTE) return capitalize(relative.format(0, "second"), locale);
  if (days <= 0 && elapsed < HOUR) return relative.format(-Math.floor(elapsed / MINUTE), "minute");
  if (days <= 0) return relative.format(-Math.floor(elapsed / HOUR), "hour");
  if (days === 1) return capitalize(relative.format(-1, "day"), locale);
  if (days < 7) return capitalize(new Intl.DateTimeFormat(locale, { weekday: "short", timeZone: TIME_ZONE }).format(time), locale);
  return new Intl.DateTimeFormat(locale, { day: "numeric", month: "short", timeZone: TIME_ZONE }).format(time);
}
