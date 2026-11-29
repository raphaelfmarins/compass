import { relativeTime } from "./relative-time";

const NOW = Date.parse("2026-11-26T14:30:00Z"); // Thursday

describe("relativeTime", () => {
  it("says just now under a minute", () => {
    expect(relativeTime("2026-11-26T14:29:40Z", NOW, "en-US")).toBe("Now");
  });

  it("uses minutes and hours today", () => {
    expect(relativeTime("2026-11-26T14:05:00Z", NOW, "en-US")).toBe("25m ago");
    expect(relativeTime("2026-11-26T12:30:00Z", NOW, "en-US")).toBe("2h ago");
  });

  it("says yesterday for the previous calendar day", () => {
    expect(relativeTime("2026-11-25T08:00:00Z", NOW, "en-US")).toBe("Yesterday");
    expect(relativeTime("2026-11-25T08:00:00Z", NOW, "pt-BR")).toBe("Ontem");
  });

  it("uses the weekday within the last week", () => {
    expect(relativeTime("2026-11-23T08:00:00Z", NOW, "en-US")).toBe("Mon");
  });

  it("uses the date for older activity", () => {
    expect(relativeTime("2026-11-12T08:00:00Z", NOW, "en-US")).toBe("Nov 12");
  });

  it("treats future timestamps (clock skew) as now", () => {
    expect(relativeTime("2026-11-26T14:31:00Z", NOW, "en-US")).toBe("Now");
  });
});
