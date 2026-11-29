"use client";

import { useRouter } from "next/navigation";
import { useTranslations } from "next-intl";
import { useId, useState, useTransition } from "react";
import { savePreferences } from "@/app/[locale]/(manager)/actions";
import { type CountryLocations, LANGUAGES, type Language, type Me } from "@/lib/api/types";
import { LANGUAGE_NAMES } from "@/lib/locale";
import { cn } from "@/lib/utils";
import { initialLocation, LocationPicker, type LocationValue } from "./location-picker";
import { PrivacyLine } from "./welcome";

/** A fixed sample, so each language shows how it writes dates and times. */
const SAMPLE = new Date("2026-11-26T14:30:00Z");

function sampleFormat(language: Language): string {
  const date = new Intl.DateTimeFormat(language, { day: "2-digit", month: "2-digit", year: "numeric", timeZone: "UTC" }).format(SAMPLE);
  const time = new Intl.DateTimeFormat(language, { hour: "numeric", minute: "2-digit", timeZone: "UTC" }).format(SAMPLE);
  return `${date} · ${time}`;
}

/** Language, Location (same control as Welcome) and Privacy. Saving applies the language to the whole app. */
export function PreferencesForm({ me, locations }: { me: Me; locations: CountryLocations[] }) {
  const t = useTranslations("manager");
  const tc = useTranslations("common");
  const router = useRouter();
  const legend = useId();
  const [language, setLanguage] = useState<Language>(me.language ?? "en-US");
  const [place, setPlace] = useState<LocationValue>(initialLocation(locations, me.location));
  const [status, setStatus] = useState<"saved" | "error">();
  const [pending, startTransition] = useTransition();

  const save = () =>
    place.location &&
    startTransition(async () => {
      const result = await savePreferences({ language, location: place.location! });
      setStatus(result.error ? "error" : "saved");
      if (!result.error) router.refresh();
    });

  return (
    <div className="flex w-full max-w-[560px] flex-col gap-7">
      <section aria-labelledby={legend} className="flex flex-col gap-2.5">
        <h2 id={legend} className="text-base font-bold">
          {t("preferences.language")}
        </h2>
        <div role="radiogroup" aria-labelledby={legend} className="flex flex-col gap-2">
          {LANGUAGES.map((value) => {
            const checked = value === language;
            return (
              <button
                key={value}
                type="button"
                role="radio"
                aria-checked={checked}
                onClick={() => setLanguage(value)}
                className={cn(
                  "flex min-h-14 items-center justify-between rounded-xl px-3.5 py-2 text-left",
                  checked ? "border-2 border-primary bg-background" : "border border-input bg-card",
                )}
              >
                <span className="flex flex-col">
                  <span className="text-[15px] font-semibold">{LANGUAGE_NAMES[value].full}</span>
                  <span className="text-[13px] text-muted-foreground">{sampleFormat(value)}</span>
                </span>
                <span aria-hidden className={cn("size-[18px] shrink-0 rounded-full", checked ? "border-[6px] border-primary" : "border-2 border-pending")} />
              </button>
            );
          })}
        </div>
        <span className="text-[13px] text-muted-foreground">{t("preferences.quotes")}</span>
      </section>
      <section className="flex flex-col gap-2.5">
        <h2 className="text-base font-bold">{t("preferences.location")}</h2>
        <p className="text-sm text-muted-foreground">{t("location.intro")}</p>
        <LocationPicker locations={locations} value={place} onChange={setPlace} />
      </section>
      <section id="privacy" className="flex flex-col gap-2.5">
        <h2 className="text-base font-bold">{t("privacy.title")}</h2>
        <PrivacyLine />
      </section>
      <div className="flex items-center gap-3">
        <button
          type="button"
          onClick={save}
          disabled={!place.location || pending}
          className="flex h-11 items-center rounded-xl bg-primary px-5 text-[15px] font-semibold text-primary-foreground disabled:opacity-50"
        >
          {t("preferences.save")}
        </button>
        <span role="status" className={cn("text-sm", status === "error" ? "text-removed-foreground" : "text-muted-foreground")}>
          {status === "saved" ? t("preferences.saved") : status === "error" ? tc("error") : null}
        </span>
      </div>
    </div>
  );
}
