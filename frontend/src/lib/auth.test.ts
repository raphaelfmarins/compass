import { redirect } from "next/navigation";
import { getAccessToken } from "./auth";

const request = vi.hoisted(() => ({ cookie: undefined as string | undefined, returnTo: null as string | null }));

vi.mock("next/headers", () => ({
  cookies: async () => ({ get: () => (request.cookie ? { value: request.cookie } : undefined) }),
  headers: async () => new Headers(request.returnTo ? { "x-compass-return-to": request.returnTo } : {}),
}));
vi.mock("next/navigation", () => ({
  redirect: vi.fn(() => {
    throw new Error("NEXT_REDIRECT");
  }),
}));

describe("getAccessToken", () => {
  beforeEach(() => {
    vi.stubEnv("AUTH_COOKIE_NAME", "compass_access_token");
    vi.stubEnv("AUTH_URL", "https://auth.compass.vox-a.ai");
    vi.mocked(redirect).mockClear();
  });

  it("returns the cookie token", async () => {
    request.cookie = "token";
    await expect(getAccessToken()).resolves.toBe("token");
  });

  it("redirects to sign in with returnTo set to the current page when the cookie is missing", async () => {
    request.cookie = undefined;
    request.returnTo = "https://compass.vox-a.ai/admin/policy?view=files";
    await expect(getAccessToken()).rejects.toThrow("NEXT_REDIRECT");
    expect(redirect).toHaveBeenCalledWith(
      "https://auth.compass.vox-a.ai/?returnTo=https%3A%2F%2Fcompass.vox-a.ai%2Fadmin%2Fpolicy%3Fview%3Dfiles",
    );
  });
});
