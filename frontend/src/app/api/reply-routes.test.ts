import { POST as preview } from "./preview/[versionId]/route";
import { POST as updateContext } from "./situations/[id]/context/route";
import { POST as postMessage } from "./situations/[id]/messages/route";
import { POST as createSituation } from "./situations/route";

const cookie = { value: "token" as string | undefined };
vi.mock("next/headers", () => ({ cookies: async () => ({ get: () => (cookie.value ? { value: cookie.value } : undefined) }) }));

const ID = "30000000-0000-4000-8000-000000000001";
const request = (body: unknown) => new Request("http://web/api", { method: "POST", body: JSON.stringify(body) });
const params = <T,>(value: T) => ({ params: Promise.resolve(value) });

describe("reply routes (BFF)", () => {
  const fetch = vi.fn();

  beforeEach(() => {
    process.env.API_BASE_URL = "http://api";
    process.env.AUTH_COOKIE_NAME = "compass_access_token";
    cookie.value = "token";
    fetch.mockReset().mockResolvedValue(new Response("event: message\ndata: {}\n\n", { headers: { "Content-Type": "text/event-stream" } }));
    vi.stubGlobal("fetch", fetch);
  });

  afterEach(() => vi.unstubAllGlobals());

  it("starts a situation, asking the API for events with the user's token, and pipes the stream", async () => {
    const response = await createSituation(request({ text: "  Can I approve it?  " }));
    expect(fetch).toHaveBeenCalledWith("http://api/situations", {
      method: "POST",
      headers: { Authorization: "Bearer token", "Content-Type": "application/json", Accept: "text/event-stream" },
      body: JSON.stringify({ text: "Can I approve it?" }),
      cache: "no-store",
    });
    expect(response.headers.get("Content-Type")).toBe("text/event-stream");
    expect(await response.text()).toBe("event: message\ndata: {}\n\n");
  });

  it("pipes the API's heartbeat comments unchanged, so a slow reply keeps the stream open", async () => {
    const events = ["event: progress\ndata: {}\n\n", ":keep-alive\n\n", "event: message\ndata: {}\n\n"];
    const body = new ReadableStream({
      start(controller) {
        events.forEach((event) => controller.enqueue(new TextEncoder().encode(event)));
        controller.close();
      },
    });
    fetch.mockResolvedValue(new Response(body, { headers: { "Content-Type": "text/event-stream" } }));

    const response = await preview(request({ location: "BR-SP", language: "pt-BR", text: "Oi" }), params({ versionId: ID }));

    expect(await response.text()).toBe(events.join(""));
  });

  it("passes JSON through when the API answers JSON", async () => {
    fetch.mockResolvedValue(Response.json({ id: "m1" }));
    const response = await postMessage(request({ text: "CLT" }), params({ id: ID }));
    expect(fetch.mock.calls[0][0]).toBe(`http://api/situations/${ID}/messages`);
    expect(response.headers.get("Content-Type")).toContain("application/json");
  });

  it("rejects an empty or oversized message and a bad id", async () => {
    expect((await createSituation(request({ text: " " }))).status).toBe(400);
    expect((await createSituation(request({ text: "x".repeat(4001) }))).status).toBe(400);
    expect((await createSituation(new Request("http://web/api", { method: "POST", body: "{" }))).status).toBe(400);
    expect((await postMessage(request({ text: "Hi" }), params({ id: "../admin" }))).status).toBe(400);
    expect(fetch).not.toHaveBeenCalled();
  });

  it("answers 401 without a session and when the API refuses the token", async () => {
    cookie.value = undefined;
    expect((await createSituation(request({ text: "Hi" }))).status).toBe(401);
    cookie.value = "token";
    fetch.mockResolvedValue(new Response(null, { status: 401 }));
    expect((await createSituation(request({ text: "Hi" }))).status).toBe(401);
  });

  it("hides other API failures behind 502", async () => {
    fetch.mockResolvedValue(new Response(null, { status: 500 }));
    expect((await createSituation(request({ text: "Hi" }))).status).toBe(502);
  });

  it("corrects the context with a PUT and streams the new answer", async () => {
    await updateContext(request({ contractType: " CLT ", location: "BR-SP" }), params({ id: ID }));
    expect(fetch.mock.calls[0][0]).toBe(`http://api/situations/${ID}/context`);
    expect(fetch.mock.calls[0][1]).toMatchObject({ method: "PUT", body: JSON.stringify({ contractType: "CLT", location: "BR-SP" }) });
  });

  it("rejects an empty or invalid context correction", async () => {
    expect((await updateContext(request({}), params({ id: ID }))).status).toBe(400);
    expect((await updateContext(request({ location: "São Paulo" }), params({ id: ID }))).status).toBe(400);
    expect(fetch).not.toHaveBeenCalled();
  });

  it("previews a version statelessly with location, language and history", async () => {
    const body = { location: "BR-SP", language: "pt-BR", text: "Posso aprovar?", history: [{ role: "MANAGER", text: "Oi" }] };
    await preview(request(body), params({ versionId: ID }));
    expect(fetch.mock.calls[0][0]).toBe(`http://api/admin/policy/versions/${ID}/preview`);
    expect(JSON.parse(fetch.mock.calls[0][1].body)).toEqual(body);
  });

  it("rejects a preview with an unknown language or location", async () => {
    expect((await preview(request({ location: "Brazil", language: "pt-BR", text: "Oi" }), params({ versionId: ID }))).status).toBe(400);
    expect((await preview(request({ location: "BR-SP", language: "de-DE", text: "Hi" }), params({ versionId: ID }))).status).toBe(400);
  });
});
