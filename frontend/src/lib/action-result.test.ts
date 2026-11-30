import { toActionResult } from "./action-result";
import { ApiError } from "./api/client";

describe("toActionResult", () => {
  it("returns an empty result on success", async () => {
    expect(await toActionResult(async () => "ok")).toEqual({});
  });

  it("returns the problem code on an API failure, never its text", async () => {
    const conflict = new ApiError(409, { title: "Conflict", status: 409, detail: "A rollout is in progress", code: "ROLLOUT_IN_PROGRESS" });
    expect(await toActionResult(async () => Promise.reject(conflict))).toEqual({ error: "ROLLOUT_IN_PROGRESS" });
  });

  it("returns UNEXPECTED for any other failure", async () => {
    expect(await toActionResult(async () => Promise.reject(new ApiError(502)))).toEqual({ error: "UNEXPECTED" });
    expect(await toActionResult(async () => Promise.reject(new Error("fetch failed")))).toEqual({ error: "UNEXPECTED" });
  });

  it("rethrows Next redirects", async () => {
    const redirect = Object.assign(new Error("NEXT_REDIRECT"), { digest: "NEXT_REDIRECT;replace;/login;307;" });
    await expect(toActionResult(async () => Promise.reject(redirect))).rejects.toBe(redirect);
  });
});
