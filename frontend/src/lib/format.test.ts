import {
  countriesLabel,
  countryName,
  formatBytes,
  formatDate,
  formatDay,
  formatLocation,
  groupLabel,
  pageRange,
  ruleScope,
  sourceLabel,
} from "./format";

describe("format", () => {
  it("formats days and dates in UTC", () => {
    expect(formatDay("2026-11-12T23:30:00Z", "en-US")).toBe("Nov 12");
    expect(formatDate("2026-12-15T00:00:00Z", "en-US")).toBe("Dec 15, 2026");
  });

  it("names countries and locations", () => {
    expect(countryName("FR", "en-US")).toBe("France");
    expect(countryName("US", "en-US", "short")).toBe("US");
    expect(countryName("BR", "en-US", "short")).toBe("Brazil");
    expect(formatLocation("BR-SP", "en-US")).toBe("SP, Brazil");
    expect(formatLocation("US", "en-US")).toBe("United States");
    expect(formatLocation(undefined, "en-US")).toBeUndefined();
    expect(countryName("not-a-code", "en-US")).toBe("not-a-code");
  });

  it("labels the countries a file covers", () => {
    const all = ["BR", "FR", "US"];
    expect(countriesLabel(["BR", "FR", "US"], all, "en-US", "All")).toBe("All");
    expect(countriesLabel(["BR", "FR"], all, "en-US", "All")).toBe("Brazil, France");
    expect(countriesLabel([], all, "en-US", "All")).toBe("");
  });

  it("describes rule scope and source", () => {
    expect(ruleScope({ countries: ["BR"], contractType: "CLT" }, "en-US", "All countries")).toBe("Brazil · CLT");
    expect(ruleScope({ countries: ["US"] }, "en-US", "All countries")).toBe("United States");
    expect(ruleScope({ countries: ["FR", "US"] }, "en-US", "All countries")).toBe("France, United States");
    expect(ruleScope({ countries: ["BR", "FR", "US"] }, "en-US", "All countries")).toBe("All countries");
    expect(sourceLabel({ fileName: "03-brasil-ferias.pdf", section: "§3.2" })).toBe("03-brasil-ferias.pdf §3.2");
    expect(sourceLabel({ fileName: "17-us-pto.txt" })).toBe("17-us-pto.txt");
  });

  it("formats sizes", () => {
    expect(formatBytes(512)).toBe("512 B");
    expect(formatBytes(12 * 1024)).toBe("12 KB");
    expect(formatBytes(1.2 * 1024 * 1024)).toBe("1.2 MB");
  });

  it("strips the domain from group names", () => {
    expect(groupLabel("managers-br@varanda.example")).toBe("managers-br");
    expect(groupLabel("Managers BR")).toBe("Managers BR");
  });

  it("computes the visible page range", () => {
    expect(pageRange(0, 20, 130)).toEqual({ from: 1, to: 20 });
    expect(pageRange(6, 20, 130)).toEqual({ from: 121, to: 130 });
    expect(pageRange(0, 20, 0)).toEqual({ from: 0, to: 0 });
  });
});
