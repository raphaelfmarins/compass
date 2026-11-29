import type { Country, CountryLocations, Location } from "./api/types";

/** Country of an ISO 3166-2 location ("BR-SP" → "BR"). */
export function countryOf(location: Location): Country {
  return location.split("-")[0] as Country;
}

export function subdivisionName(locations: CountryLocations[], location: Location): string | undefined {
  return locations.find((c) => c.country === countryOf(location))?.subdivisions.find((s) => s.code === location)?.name;
}

/** "São Paulo, Brazil", from the supported locations and the localized country name. */
export function locationLabel(locations: CountryLocations[], location: Location, countryName: (code: Country) => string): string {
  return placeName(subdivisionName(locations, location), countryName(countryOf(location)));
}

/** "São Paulo, Brazil"; the country alone without a subdivision name. */
export function placeName(subdivision: string | undefined, country: string): string {
  return subdivision ? `${subdivision}, ${country}` : country;
}
