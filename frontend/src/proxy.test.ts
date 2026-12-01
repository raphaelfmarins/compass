import { NextRequest } from "next/server";
import { logger } from "@/lib/logger";
import { proxy } from "./proxy";

const fetchRoles = vi.fn<typeof fetch>();

function request(path: string, cookies: Record<string, string> = {}): NextRequest {
  const cookie = Object.entries(cookies)
    .map(([name, value]) => `${name}=${value}`)
    .join("; ");
  return new NextRequest(`http://web:3000${path}`, {
    headers: { cookie, "x-forwarded-host": "compass.example", "x-forwarded-proto": "https" },
  });
}

function respondRoles(...roles: string[]) {
  fetchRoles.mockResolvedValue(Response.json({ roles }));
}

const signedIn = { compass_access_token: "token" };

let timeoutSpy: ReturnType<typeof vi.spyOn>;

describe("proxy", () => {
  beforeEach(() => {
    timeoutSpy = vi.spyOn(AbortSignal, "timeout");
    vi.stubEnv("AUTH_COOKIE_NAME", "compass_access_token");
    vi.stubEnv("API_BASE_URL", "http://api");
    vi.stubGlobal("fetch", fetchRoles);
    fetchRoles.mockReset();
    vi.spyOn(logger, "warn").mockImplementation(() => {});
    vi.spyOn(logger, "info").mockImplementation(() => {});
  });

  afterEach(() => {
    vi.unstubAllEnvs();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  describe("on the landing page", () => {
    it("redirects an admin who is not a manager to the Admin app before any HTML", async () => {
      respondRoles("ADMIN");

      const response = await proxy(request("/", signedIn));

      expect(response.status).toBe(307);
      expect(response.headers.get("location")).toBe("https://compass.example/admin/policy");
      const [url, init] = fetchRoles.mock.calls[0];
      expect(url).toBe("http://api/me/roles");
      expect(new Headers(init?.headers).get("Authorization")).toBe("Bearer token");
    });

    it("redirects a user with both roles who has not chosen the Manager app", async () => {
      respondRoles("ADMIN", "MANAGER");

      const response = await proxy(request("/", signedIn));

      expect(response.headers.get("location")).toBe("https://compass.example/admin/policy");
    });

    it("serves the Manager app to a user with both roles who chose it", async () => {
      respondRoles("ADMIN", "MANAGER");

      const response = await proxy(request("/", { ...signedIn, compass_app: "manager" }));

      expectRewriteTo(response, "/en-US");
    });

    it("serves the Manager app to a manager", async () => {
      respondRoles("MANAGER");

      expectRewriteTo(await proxy(request("/", signedIn)), "/en-US");
    });

    it("leaves a user without a token to the page's sign-in redirect", async () => {
      expectRewriteTo(await proxy(request("/")), "/en-US");
      expect(fetchRoles).not.toHaveBeenCalled();
    });

    it("leaves an expired token to the page's sign-in redirect without a warning", async () => {
      fetchRoles.mockResolvedValue(new Response(null, { status: 401 }));

      expectRewriteTo(await proxy(request("/", signedIn)), "/en-US");
      expect(logger.warn).not.toHaveBeenCalled();
    });

    it("serves the page and warns without personal data when the API fails", async () => {
      fetchRoles.mockResolvedValue(new Response(null, { status: 503 }));

      expectRewriteTo(await proxy(request("/", signedIn)), "/en-US");
      expect(logger.warn).toHaveBeenCalledWith({ err: "API responded 503" }, "Landing redirect skipped");
    });

    it.each([
      ["unreachable", () => fetchRoles.mockRejectedValue(new TypeError("fetch failed")), "fetch failed"],
      [
        "too slow",
        () => fetchRoles.mockRejectedValue(new DOMException("The operation timed out.", "TimeoutError")),
        expect.stringContaining("timed out"),
      ],
      ["answers without roles", () => fetchRoles.mockResolvedValue(Response.json({})), "API answered without roles"],
    ])("serves the page and warns when the API is %s", async (_, answer, err) => {
      answer();

      expectRewriteTo(await proxy(request("/", signedIn)), "/en-US");
      expect(logger.warn).toHaveBeenCalledWith({ err }, "Landing redirect skipped");
    });

    it("gives up on the roles after one second", async () => {
      respondRoles("ADMIN");

      await proxy(request("/", signedIn));

      const signal = fetchRoles.mock.calls[0][1]?.signal;
      expect(signal).toBeInstanceOf(AbortSignal);
      expect(timeoutSpy).toHaveBeenCalledWith(1000);
    });

    it.each([
      ["ok", () => respondRoles("MANAGER")],
      ["unauthorized", () => fetchRoles.mockResolvedValue(new Response(null, { status: 401 }))],
      ["failed", () => fetchRoles.mockResolvedValue(new Response(null, { status: 503 }))],
      [
        "timeout",
        () => fetchRoles.mockRejectedValue(new DOMException("The operation timed out.", "TimeoutError")),
      ],
    ])("logs how long the roles took with outcome %s and nothing else", async (outcome, answer) => {
      answer();

      await proxy(request("/", signedIn));

      expect(logger.info).toHaveBeenCalledExactlyOnceWith(
        { durationMs: expect.any(Number), outcome },
        "Landing roles lookup",
      );
    });

    it("does not log a roles lookup without a token", async () => {
      await proxy(request("/"));

      expect(logger.info).not.toHaveBeenCalled();
    });

    it("serves the page and warns when the API URL is not configured", async () => {
      vi.stubEnv("API_BASE_URL", "");

      expectRewriteTo(await proxy(request("/", signedIn)), "/en-US");
      expect(logger.warn).toHaveBeenCalledWith(
        { err: "Missing environment variable API_BASE_URL" },
        "Landing redirect skipped",
      );
    });

    it("does not redirect a server action or a prefetch", async () => {
      respondRoles("ADMIN");
      const action = new NextRequest("http://web:3000/", {
        method: "POST",
        headers: { cookie: "compass_access_token=token", "next-action": "id" },
      });
      const prefetch = new NextRequest("http://web:3000/", {
        headers: { cookie: "compass_access_token=token", "next-router-prefetch": "1" },
      });

      expectRewriteTo(await proxy(action), "/en-US");
      expectRewriteTo(await proxy(prefetch), "/en-US");
      expect(fetchRoles).not.toHaveBeenCalled();
    });
  });

  it("does not call the API outside the landing page", async () => {
    const response = await proxy(request("/situations", { ...signedIn, compass_locale: "pt-BR" }));

    expectRewriteTo(response, "/pt-BR/situations");
    expect(fetchRoles).not.toHaveBeenCalled();
  });

  it("passes the public page URL to Server Components", async () => {
    const response = await proxy(request("/situations?_rsc=1"));

    expect(response.headers.get("x-middleware-request-x-compass-return-to")).toBe(
      "https://compass.example/situations",
    );
  });
});

function expectRewriteTo(response: Response, pathname: string) {
  expect(new URL(response.headers.get("x-middleware-rewrite") ?? "").pathname).toBe(pathname);
}
