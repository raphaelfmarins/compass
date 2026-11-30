import { COUNTRIES } from "./api/types";

const TIME_ZONE = "UTC";

export function formatDay(iso: string, locale: string): string {
  return new Intl.DateTimeFormat(locale, { day: "numeric", month: "short", timeZone: TIME_ZONE }).format(new Date(iso));
}

export function formatDate(iso: string, locale: string): string {
  return new Intl.DateTimeFormat(locale, { day: "numeric", month: "short", year: "numeric", timeZone: TIME_ZONE }).format(
    new Date(iso),
  );
}

/** Country name; the short style abbreviates long names (e.g. "US"). */
export function countryName(code: string, locale: string, style: "long" | "short" = "long"): string {
  try {
    return new Intl.DisplayNames([locale], { type: "region", style }).of(code) ?? code;
  } catch {
    return code;
  }
}

/** ISO 3166-2 code (e.g. "BR-SP") as "SP, Brazil"; a bare country code as its name. */
export function formatLocation(code: string | undefined, locale: string): string | undefined {
  if (!code) return undefined;
  const [country, subdivision] = code.split("-");
  const name = countryName(country, locale);
  return subdivision ? `${subdivision}, ${name}` : name;
}

/** Countries a file covers, or allLabel when it covers every given country. */
export function countriesLabel(codes: string[], all: string[], locale: string, allLabel: string): string {
  if (all.length > 0 && all.every((c) => codes.includes(c))) return allLabel;
  return codes.map((c) => countryName(c, locale)).join(", ");
}

/** Who a rule applies to, e.g. "Brazil · CLT", or allLabel for a rule of every country. */
export function ruleScope(appliesTo: { countries: string[]; contractType?: string }, locale: string, allLabel: string): string {
  return [countriesLabel(appliesTo.countries, COUNTRIES, locale, allLabel), appliesTo.contractType].filter(Boolean).join(" · ");
}

/** Where a rule comes from, e.g. "03-brasil-ferias.pdf §3.2". */
export function sourceLabel(source: { fileName: string; section?: string }): string {
  return source.section ? `${source.fileName} ${source.section}` : source.fileName;
}

const UNITS =["B", "KB", "MB", "GB"];

export function formatBytes(bytes: number): string {
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < UNITS.length - 1) {
    value /= 1024;
    unit++;
  }
  const rounded = unit === 0 || value >= 10 ? Math.round(value) : Math.round(value * 10) / 10;
  return `${rounded} ${UNITS[unit]}`;
}

/** Group name without the email domain, e.g. "managers-br@acme.com" → "managers-br". */
export function groupLabel(name: string): string {
  return name.split("@")[0];
}

export function pageRange(page: number, size: number, total: number): { from: number; to: number } {
  if (total === 0) return { from: 0, to: 0 };
  return { from: page * size + 1, to: Math.min(total, (page + 1) * size) };
}
