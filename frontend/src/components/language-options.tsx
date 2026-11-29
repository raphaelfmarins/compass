import { LANGUAGES, type Language } from "@/lib/api/types";
import { LANGUAGE_NAMES } from "@/lib/locale";
import { cn } from "@/lib/utils";

/** A fixed sample, so each language shows how it writes dates and times. */
const SAMPLE = new Date("2026-11-26T14:30:00Z");

function sampleFormat(language: Language): string {
  const date = new Intl.DateTimeFormat(language, { day: "2-digit", month: "2-digit", year: "numeric", timeZone: "UTC" }).format(SAMPLE);
  const time = new Intl.DateTimeFormat(language, { hour: "numeric", minute: "2-digit", timeZone: "UTC" }).format(SAMPLE);
  return `${date} · ${time}`;
}

type Props = { value: Language; onChange: (language: Language) => void; labelledBy: string };

/** Language radio group: each language in its own name with a date and time sample (Manager and Admin preferences). */
export function LanguageOptions({ value, onChange, labelledBy }: Props) {
  return (
    <div role="radiogroup" aria-labelledby={labelledBy} className="flex flex-col gap-2">
      {LANGUAGES.map((language) => {
        const checked = language === value;
        return (
          <button
            key={language}
            type="button"
            role="radio"
            aria-checked={checked}
            onClick={() => onChange(language)}
            className={cn(
              "flex min-h-14 items-center justify-between rounded-xl px-3.5 py-2 text-left",
              checked ? "border-2 border-primary bg-background" : "border border-input bg-card",
            )}
          >
            <span className="flex flex-col">
              <span className="text-[15px] font-semibold">{LANGUAGE_NAMES[language].full}</span>
              <span className="text-[13px] text-muted-foreground">{sampleFormat(language)}</span>
            </span>
            <span aria-hidden className={cn("size-[18px] shrink-0 rounded-full", checked ? "border-[6px] border-primary" : "border-2 border-pending")} />
          </button>
        );
      })}
    </div>
  );
}
