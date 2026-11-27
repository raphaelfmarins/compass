import { fallbackUrl, refreshDelay, startSessionRefresh, type SessionRefreshDeps } from "./session-refresh";

const AUTH_URL = "https://auth.compass.vox-a.ai";
const PAGE = "https://compass.vox-a.ai/admin/policy?view=files";
const NOW = Date.parse("2026-11-27T12:00:00Z");
const inMinutes = (minutes: number) => (NOW + minutes * 60_000) / 1000;

const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status });

describe("refreshDelay", () => {
  it("is 5 minutes before expiry minus jitter", () => {
    expect(refreshDelay(inMinutes(60), NOW, 0)).toBe(55 * 60_000);
    expect(refreshDelay(inMinutes(60), NOW, 0.5)).toBe(55 * 60_000 - 15_000);
  });

  it("is immediate when the token is about to expire", () => {
    expect(refreshDelay(inMinutes(2), NOW, 0)).toBe(0);
  });
});

describe("fallbackUrl", () => {
  it("points to the refresh endpoint with returnTo", () => {
    expect(fallbackUrl(AUTH_URL, PAGE)).toBe(
      "https://auth.compass.vox-a.ai/session/refresh?returnTo=https%3A%2F%2Fcompass.vox-a.ai%2Fadmin%2Fpolicy%3Fview%3Dfiles",
    );
  });
});

describe("startSessionRefresh", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(NOW);
  });
  afterEach(() => vi.useRealTimers());

  function start(responses: Array<Response | Error>, expiresAt = inMinutes(60)) {
    const deps: SessionRefreshDeps = {
      authUrl: AUTH_URL,
      fetch: vi.fn(async () => {
        const next = responses.shift();
        if (!next || next instanceof Error) throw next ?? new Error("no response");
        return next;
      }),
      now: () => Date.now(),
      random: () => 0,
      setTimeout: (run, ms) => setTimeout(run, ms),
      clearTimeout: (id) => clearTimeout(id as ReturnType<typeof setTimeout>),
      href: () => PAGE,
      assign: vi.fn(),
      onRevoked: vi.fn(),
    };
    return { deps, session: startSessionRefresh(expiresAt, deps) };
  }

  it("refreshes 5 minutes before expiry and schedules the next refresh from the response", async () => {
    const { deps } = start([json(200, { expiresAt: inMinutes(115) }), json(200, { expiresAt: inMinutes(175) })]);

    await vi.advanceTimersByTimeAsync(55 * 60_000 - 1);
    expect(deps.fetch).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1);
    expect(deps.fetch).toHaveBeenCalledWith(`${AUTH_URL}/session/refresh`, { method: "POST", credentials: "include" });

    await vi.advanceTimersByTimeAsync(55 * 60_000);
    expect(deps.fetch).toHaveBeenCalledTimes(2);
  });

  it("redirects to the fallback when the session expired", async () => {
    const { deps } = start([json(401, { error: "session_expired" })]);
    await vi.advanceTimersByTimeAsync(55 * 60_000);
    expect(deps.assign).toHaveBeenCalledWith(fallbackUrl(AUTH_URL, PAGE));
    expect(deps.onRevoked).not.toHaveBeenCalled();
  });

  it("reports revoked access without redirecting or retrying", async () => {
    const { deps } = start([json(403, { error: "access_revoked" })]);
    await vi.advanceTimersByTimeAsync(55 * 60_000);
    expect(deps.onRevoked).toHaveBeenCalledOnce();
    expect(deps.assign).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(120 * 60_000);
    expect(deps.fetch).toHaveBeenCalledOnce();
  });

  it("retries a network failure once after 10 s", async () => {
    const { deps } = start([new TypeError("offline"), json(200, { expiresAt: inMinutes(120) })]);
    await vi.advanceTimersByTimeAsync(55 * 60_000);
    await vi.advanceTimersByTimeAsync(10_000);
    expect(deps.fetch).toHaveBeenCalledTimes(2);
    expect(deps.assign).not.toHaveBeenCalled();
  });

  it("falls back on the next navigation after the retry fails", async () => {
    const { deps, session } = start([new TypeError("offline"), new TypeError("offline")]);
    await vi.advanceTimersByTimeAsync(55 * 60_000 + 10_000);
    expect(deps.assign).not.toHaveBeenCalled();

    session.onNavigate();
    expect(deps.assign).toHaveBeenCalledWith(fallbackUrl(AUTH_URL, PAGE));
  });

  it("does nothing on navigation while refreshes succeed", () => {
    const { deps, session } = start([]);
    session.onNavigate();
    expect(deps.assign).not.toHaveBeenCalled();
  });

  it("refreshes when the tab becomes visible past the due time, not before", async () => {
    const { deps, session } = start([json(200, { expiresAt: inMinutes(180) })]);
    session.refreshIfDue();
    expect(deps.fetch).not.toHaveBeenCalled();

    vi.setSystemTime(NOW + 56 * 60_000);
    session.refreshIfDue();
    await vi.advanceTimersByTimeAsync(0);
    expect(deps.fetch).toHaveBeenCalledOnce();
  });

  it("stops refreshing when stopped", async () => {
    const { deps, session } = start([]);
    session.stop();
    await vi.advanceTimersByTimeAsync(60 * 60_000);
    expect(deps.fetch).not.toHaveBeenCalled();
  });
});
