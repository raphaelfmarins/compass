import type { CountryLocations } from "./api/types";
import { countryOf, locationLabel, subdivisionName } from "./locations";

const names = { BR: "Brazil", FR: "France", US: "United States" } as const;
const locations: CountryLocations[] = [
  { country: "BR", subdivisions: [{ code: "BR-SP", name: "São Paulo" }] },
  { country: "FR", subdivisions: [{ code: "FR-ARA", name: "Auvergne-Rhône-Alpes" }] },
];

describe("locations", () => {
  it("reads the country and the subdivision name", () => {
    expect(countryOf("BR-SP")).toBe("BR");
    expect(subdivisionName(locations, "FR-ARA")).toBe("Auvergne-Rhône-Alpes");
    expect(subdivisionName(locations, "BR-RJ")).toBeUndefined();
    expect(subdivisionName(locations, "US-TX")).toBeUndefined();
  });

  it("labels a location as subdivision and country, or the country alone when unknown", () => {
    expect(locationLabel(locations, "BR-SP", (c) => names[c])).toBe("São Paulo, Brazil");
    expect(locationLabel(locations, "US-TX", (c) => names[c])).toBe("United States");
  });
});
