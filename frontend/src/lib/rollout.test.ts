import { defaultRolloutDates, isoDay, toRolloutRequest } from "./rollout";

describe("rollout form", () => {
  it("defaults every country to now", () => {
    expect(defaultRolloutDates(["BR", "FR", "US"])).toEqual({ BR: null, FR: null, US: null });
  });

  it("omits activatesAt for now and sends dates at midnight UTC", () => {
    expect(toRolloutRequest({ BR: null, FR: "2026-12-15" })).toEqual({
      activations: [{ country: "BR" }, { country: "FR", activatesAt: "2026-12-15T00:00:00Z" }],
    });
  });

  it("formats today as an ISO day", () => {
    expect(isoDay(new Date("2026-11-27T15:00:00Z"))).toBe("2026-11-27");
  });
});
