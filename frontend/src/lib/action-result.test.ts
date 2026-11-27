import { toActionResult } from "./action-result";

describe("toActionResult", () => {
  it("returns an empty result on success", async () => {
    expect(await toActionResult(async () => "ok")).toEqual({});
  });

  it("returns the error message on failure", async () => {
    expect(await toActionResult(async () => Promise.reject(new Error("Rollout pending")))).toEqual({ error: "Rollout pending" });
    expect(await toActionResult(async () => Promise.reject("boom"))).toEqual({ error: "boom" });
  });

  it("rethrows Next redirects", async () => {
    const redirect = Object.assign(new Error("NEXT_REDIRECT"), { digest: "NEXT_REDIRECT;replace;/login;307;" });
    await expect(toActionResult(async () => Promise.reject(redirect))).rejects.toBe(redirect);
  });
});
