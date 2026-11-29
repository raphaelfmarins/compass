import { countryOf, locationLabel, SUBDIVISIONS, subdivisionName } from "./locations";

const names = { BR: "Brazil", FR: "France", US: "United States" } as const;

describe("locations", () => {
  it("lists ISO 3166-2 codes per country", () => {
    expect(SUBDIVISIONS.BR).toHaveLength(27);
    expect(SUBDIVISIONS.FR).toHaveLength(13);
    expect(SUBDIVISIONS.US).toHaveLength(51);
    expect(SUBDIVISIONS.FR.find((s) => s.code === "FR-ARA")?.name).toBe("Auvergne-Rhône-Alpes");
  });

  it("reads the country and the subdivision name", () => {
    expect(countryOf("BR-SP")).toBe("BR");
    expect(countryOf("DE-BY")).toBeUndefined();
    expect(subdivisionName("US-TX")).toBe("Texas");
    expect(subdivisionName("BR-XX")).toBeUndefined();
  });

  it("labels a location as subdivision and country", () => {
    expect(locationLabel("BR-SP", (c) => names[c])).toBe("São Paulo, Brazil");
    expect(locationLabel("BR-XX", (c) => names[c])).toBe("Brazil");
    expect(locationLabel("DE-BY", (c) => names[c])).toBe("DE-BY");
  });
});
