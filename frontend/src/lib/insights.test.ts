import type { Insights } from "./api/types";
import { chart, insightsHref, parseInsightsQuery, percentOf, shareOfMax, signedPercent } from "./insights";

type Week = Insights["weeks"][number];

const week = (n: number, total?: number, outcomes: Week["outcomes"] = {}): Week => ({
  week: `2026-W${String(n).padStart(2, "0")}`,
  total,
  outcomes,
});

describe("parseInsightsQuery", () => {
  it("defaults to all countries over the last 4 weeks", () => {
    expect(parseInsightsQuery({})).toEqual({ period: "P4W" });
  });

  it("keeps a known country and period", () => {
    expect(parseInsightsQuery({ country: "FR", period: "P12M" })).toEqual({ country: "FR", period: "P12M" });
  });

  it("ignores unknown or repeated values", () => {
    expect(parseInsightsQuery({ country: "XX", period: "P3W" })).toEqual({ period: "P4W" });
    expect(parseInsightsQuery({ country: ["BR", "FR"], period: ["P6M"] })).toEqual({ period: "P4W" });
  });
});

describe("insightsHref", () => {
  it("builds the URL from the current params and a patch, leaving out defaults", () => {
    expect(insightsHref({ period: "P4W" }, {})).toBe("/admin/insights");
    expect(insightsHref({ period: "P12W" }, { country: "BR" })).toBe("/admin/insights?country=BR&period=P12W");
    expect(insightsHref({ country: "BR", period: "P12W" }, { country: undefined, period: "P4W" })).toBe("/admin/insights");
  });
});

describe("percentOf", () => {
  it("rounds to a whole percent of the total", () => {
    expect(percentOf(264, 412)).toBe("64%");
    expect(percentOf(0, 0)).toBe("0%");
  });

  it("is undefined when either count is hidden", () => {
    expect(percentOf(undefined, 412)).toBeUndefined();
    expect(percentOf(10, undefined)).toBeUndefined();
  });
});

describe("signedPercent", () => {
  it("shows the sign of a change", () => {
    expect(signedPercent(26)).toBe("+26%");
    expect(signedPercent(-4)).toBe("-4%");
    expect(signedPercent(0)).toBe("0%");
  });
});

describe("shareOfMax", () => {
  it("is the bar width of a count against the largest shown count", () => {
    expect(shareOfMax(37, [74, 37, undefined])).toBe(50);
    expect(shareOfMax(undefined, [74])).toBe(0);
    expect(shareOfMax(0, [0, undefined])).toBe(0);
  });
});

describe("chart", () => {
  it("scales segments to the tallest week and labels weeks by number", () => {
    const result = chart([
      week(46, 20, { solvedByManagers: 10, broughtToHr: 5, notKnown: 5 }),
      week(47, 40, { solvedByManagers: 30, broughtToHr: 10, notKnown: 0 }),
    ]);

    expect(result.showTotals).toBe(true);
    expect(result.bars[0]).toEqual({ label: "W46", total: 20, heights: { solved: 48, hr: 24, unknown: 24 } });
    expect(result.bars[1].heights).toEqual({ solved: 143, hr: 48, unknown: 0 });
  });

  it("draws hidden counts with no height", () => {
    const { bars } = chart([week(47, undefined, { solvedByManagers: 6 })]);
    expect(bars[0]).toEqual({ label: "W47", total: undefined, heights: { solved: 190, hr: 0, unknown: 0 } });
  });

  it("thins labels and drops totals when there are many weeks", () => {
    const result = chart(Array.from({ length: 52 }, (_, i) => week(i + 1, 10)));

    expect(result.showTotals).toBe(false);
    expect(result.bars.filter((bar) => bar.label).length).toBeLessThanOrEqual(13);
    expect(result.bars[51].label).toBe("W52");
  });

  it("handles weeks with nothing to show", () => {
    expect(chart([week(1, 0)]).bars[0].heights).toEqual({ solved: 0, hr: 0, unknown: 0 });
  });
});
