"use client";

import { Check, Lock } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useLocale, useTranslations } from "next-intl";
import { useState, useTransition } from "react";
import { savePreferences, setLanguage } from "@/app/[locale]/(manager)/actions";
import { type CountryLocations, LANGUAGES, type Language, type Me } from "@/lib/api/types";
import { countryName } from "@/lib/format";
import { isLocale, LANGUAGE_NAMES } from "@/lib/locale";
import { locationLabel } from "@/lib/locations";
import { Logo } from "@/components/logo";
import { firstName, PREFERENCES_PATH } from "@/lib/manager";
import { cn } from "@/lib/utils";
import { CHIP } from "./situation-dialogs";
import { initialLocation, LocationPicker, type LocationValue } from "./location-picker";

const STEPS = ["language", "location", "ready"] as const;

/** First access: Language → Location → Ready. Each step saves as it completes; the language applies at once. */
export function Welcome({ me, locations }: { me: Me; locations: CountryLocations[] }) {
  const t = useTranslations("manager.welcome");
  const tc = useTranslations("common");
  const locale = useLocale();
  const router = useRouter();
  const [step, setStep] = useState(0);
  const [language, setChosen] = useState<Language>(me.language ?? (isLocale(locale) ? locale : "en-US"));
  const [place, setPlace] = useState<LocationValue>(initialLocation(locations, me.location));
  const [error, setError] = useState(false);
  const [pending, startTransition] = useTransition();

  const pickLanguage = (value: Language) => {
    setChosen(value);
    setStep(1);
    startTransition(async () => {
      await setLanguage(value);
      router.refresh();
    });
  };

  const saveLocation = () =>
    place.location &&
    startTransition(async () => {
      const result = await savePreferences({ language, location: place.location! });
      setError(!!result.error);
      if (!result.error) setStep(2);
    });

  const summary = [LANGUAGE_NAMES[language].full, place.location && locationLabel(locations, place.location, (c) => countryName(c, locale))];

  return (
    <div className="flex w-full max-w-[560px] flex-col gap-7 rounded-[20px] border bg-card p-6 shadow-[0_4px_18px_rgba(22,33,28,0.06)] md:p-9">
      <div className="flex flex-col gap-2.5">
        <Logo size={40} />
        <h1 className="font-heading text-[30px] leading-tight font-bold">{t("title", { name: firstName(me.name) })}</h1>
        <p className="text-[15px] leading-[22px] text-secondary-foreground">
          {me.companyName ? t("intro", { company: me.companyName }) : t("introGeneric")}
        </p>
      </div>
      <ol aria-label={t("steps")} className="flex flex-col">
        {STEPS.map((key, index) => {
          const state = index < step ? "done" : index === step ? "current" : "pending";
          const last = index === STEPS.length - 1;
          return (
            <li key={key} aria-current={state === "current" ? "step" : undefined} className="flex gap-3.5">
              <div className="flex flex-col items-center">
                <span
                  aria-hidden
                  className={cn(
                    "flex size-7 shrink-0 items-center justify-center rounded-full text-[13px]",
                    state === "done" && "bg-primary text-primary-foreground",
                    state === "current" && "border-2 border-primary bg-accent font-bold text-accent-foreground",
                    state === "pending" && "border-2 border-input bg-card font-semibold text-muted-foreground",
                  )}
                >
                  {state === "done" ? <Check className="size-4" strokeWidth={2.6} /> : index + 1}
                </span>
                {!last && <span className={cn("my-1 min-h-5 w-0.5 flex-1", index < step ? "bg-primary" : "bg-border")} />}
              </div>
              <div className={cn("flex min-w-0 flex-1 flex-col gap-2.5 pt-[3px]", !last && "pb-6")}>
                <h2 className={cn("text-base leading-[22px]", state === "current" ? "font-bold" : "font-semibold", state === "pending" && "text-muted-foreground")}>
                  {t(key)}
                </h2>
                {state === "done" && index < 2 && (
                  <div className="flex items-center gap-3 text-sm text-secondary-foreground">
                    <span>{summary[index]}</span>
                    <button type="button" onClick={() => setStep(index)} className="min-h-8 font-semibold text-primary">
                      {t("change")}
                    </button>
                  </div>
                )}
                {state === "pending" && <p className="text-sm text-muted-foreground">{t(`${key}Hint`)}</p>}
                {state === "current" && key === "language" && (
                  <div role="group" aria-label={t("language")} className="flex flex-wrap gap-2">
                    {LANGUAGES.map((value) => (
                      <button key={value} type="button" aria-pressed={value === language} onClick={() => pickLanguage(value)} className={cn(CHIP, "font-medium")}>
                        {LANGUAGE_NAMES[value].short}
                      </button>
                    ))}
                  </div>
                )}
                {state === "current" && key === "location" && (
                  <>
                    <LocationHint />
                    <LocationPicker locations={locations} value={place} onChange={setPlace} />
                    {error && (
                      <p role="alert" className="text-sm text-removed-foreground">
                        {tc("error")}
                      </p>
                    )}
                    <button
                      type="button"
                      onClick={saveLocation}
                      disabled={!place.location || pending}
                      className="flex h-11 items-center self-start rounded-xl bg-primary px-5 text-[15px] font-semibold text-primary-foreground disabled:opacity-50"
                    >
                      {t("continue")}
                    </button>
                  </>
                )}
                {state === "current" && key === "ready" && (
                  <>
                    <p className="text-sm text-muted-foreground">{t("readyBody")}</p>
                    <PrivacyLine link />
                    <Link
                      href="/"
                      className="flex h-11 items-center self-start rounded-xl bg-primary px-5 text-[15px] font-semibold text-primary-foreground"
                    >
                      {t("start")}
                    </Link>
                  </>
                )}
              </div>
            </li>
          );
        })}
      </ol>
    </div>
  );
}

function LocationHint() {
  const t = useTranslations("manager.location");
  return <p className="text-sm text-muted-foreground">{t("intro")}</p>;
}

/** "Only you can see your situations." with an optional link to Privacy in Preferences. */
export function PrivacyLine({ link }: { link?: boolean }) {
  const t = useTranslations("manager.privacy");
  return (
    <p className="flex items-center gap-1.5 text-sm text-muted-foreground">
      <Lock className="size-4 shrink-0" aria-hidden />
      {t("only")}
      {link && (
        <Link href={`${PREFERENCES_PATH}#privacy`} className="font-semibold text-primary">
          {t("title")}
        </Link>
      )}
    </p>
  );
}
