import { version } from "@/test/fixtures";
import { BFF_CACHE_LIFE, cacheLifeUntil, nextActivation } from "./cache-life";

const now = Date.parse("2026-11-27T12:00:00Z");

describe("nextActivation", () => {
  it("is the earliest scheduled activation of any version", () => {
    const rolling = version({
      status: "ROLLING_OUT",
      countries: [
        { country: "BR", state: "LIVE", activatesAt: "2026-11-01T00:00:00Z" },
        { country: "FR", state: "SCHEDULED", activatesAt: "2026-12-05T00:00:00Z" },
        { country: "US", state: "SCHEDULED", activatesAt: "2026-11-28T00:00:00Z" },
      ],
    });
    expect(nextActivation({ versions: [rolling, version({ id: "v-old" })], rolloutPending: true })).toBe("2026-11-28T00:00:00Z");
  });

  it("is undefined without scheduled activations", () => {
    expect(nextActivation({ versions: [version()], rolloutPending: false })).toBeUndefined();
  });
});

describe("cacheLifeUntil", () => {
  it("keeps the default lifetime without an activation", () => {
    expect(cacheLifeUntil(undefined, now)).toEqual(BFF_CACHE_LIFE);
  });

  it("caps every timer at the time left until the activation", () => {
    expect(cacheLifeUntil("2026-11-27T12:00:10Z", now)).toEqual({ stale: 10, revalidate: 10, expire: 10 });
    expect(cacheLifeUntil("2026-11-27T12:10:00Z", now)).toEqual({ stale: 300, revalidate: 30, expire: 600 });
  });

  it("keeps the default when the activation is further away than the default", () => {
    expect(cacheLifeUntil("2026-12-27T12:00:00Z", now)).toEqual(BFF_CACHE_LIFE);
  });

  it("never goes below one second", () => {
    expect(cacheLifeUntil("2026-11-27T11:00:00Z", now)).toEqual({ stale: 1, revalidate: 1, expire: 1 });
  });
});
