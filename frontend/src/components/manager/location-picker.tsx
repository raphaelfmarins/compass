"use client";

import { useLocale, useTranslations } from "next-intl";
import { useId } from "react";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import type { Country, CountryLocations, Location } from "@/lib/api/types";
import { countryName } from "@/lib/format";
import { countryOf } from "@/lib/locations";
import { cn } from "@/lib/utils";

export type LocationValue = { country: Country; location?: Location };

type Props = { locations: CountryLocations[]; value: LocationValue; onChange: (value: LocationValue) => void };

/**
 * Country as a segmented control, state as a select, from the supported locations; changing the country clears the
 * state. Welcome, Preferences and the situation's context.
 */
export function LocationPicker({ locations, value, onChange }: Props) {
  const t = useTranslations("manager.location");
  const locale = useLocale();
  const countryLabel = useId();
  const subdivisions = locations.find((c) => c.country === value.country)?.subdivisions ?? [];
  return (
    <>
      <div className="flex flex-col gap-1.5">
        <span id={countryLabel} className="text-[13px] font-semibold text-secondary-foreground">
          {t("country")}
        </span>
        <div
          role="radiogroup"
          aria-labelledby={countryLabel}
          style={{ gridTemplateColumns: `repeat(${locations.length}, minmax(0, 1fr))` }}
          className="grid rounded-xl bg-track p-1"
        >
          {locations.map(({ country }) => {
            const selected = country === value.country;
            return (
              <button
                key={country}
                type="button"
                role="radio"
                aria-checked={selected}
                onClick={() => !selected && onChange({ country })}
                className={cn(
                  "min-h-10 rounded-[9px] px-1 text-[13px] whitespace-nowrap",
                  selected ? "bg-card font-semibold text-foreground shadow-xs" : "font-medium text-secondary-foreground",
                )}
              >
                {countryName(country, locale)}
              </button>
            );
          })}
        </div>
      </div>
      <label className="flex flex-col gap-1.5 text-[13px] font-semibold text-secondary-foreground">
        {t("state")}
        <Select value={value.location ?? ""} onValueChange={(location) => onChange({ country: value.country, location })}>
          <SelectTrigger aria-label={t("state")} className="font-normal text-foreground">
            <SelectValue placeholder={t("choose")} />
          </SelectTrigger>
          <SelectContent>
            {subdivisions.map((subdivision) => (
              <SelectItem key={subdivision.code} value={subdivision.code}>
                {subdivision.name}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </label>
    </>
  );
}

/** Initial picker value: the given location, else the first supported country with no state yet. */
export function initialLocation(locations: CountryLocations[], location?: Location): LocationValue {
  return location ? { country: countryOf(location), location } : { country: locations[0]?.country ?? "BR" };
}
