import { screen } from "@testing-library/react";
import { renderWithIntl } from "@/test/render";
import { SessionControls } from "./session-controls";

vi.mock("next/navigation", () => ({
  usePathname: () => "/admin/policy",
  useSearchParams: () => new URLSearchParams(),
}));

const AUTH_URL = "https://auth.compass.vox-a.ai";

describe("SessionControls", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("signs out with a top-level POST to the auth service", () => {
    renderWithIntl(<SessionControls authUrl={AUTH_URL} />);
    const form = screen.getByRole("button", { name: "Sign out" }).closest("form")!;
    expect(form).toHaveAttribute("method", "post");
    expect(form).toHaveAttribute("action", `${AUTH_URL}/session/signout`);
  });

  it("shows the no-access screen when the refresh reports revoked access", async () => {
    const fetchMock = vi.fn(async () => new Response(JSON.stringify({ error: "access_revoked" }), { status: 403 }));
    vi.stubGlobal("fetch", fetchMock);
    renderWithIntl(<SessionControls authUrl={AUTH_URL} expiresAt={Date.now() / 1000} />);

    expect(await screen.findByRole("alert")).toHaveTextContent("You no longer have access to Compass. Talk to your admin.");
    expect(screen.getByRole("link", { name: "Sign in with another account" })).toHaveAttribute("href", `${AUTH_URL}/sign-in`);
    expect(fetchMock).toHaveBeenCalledWith(`${AUTH_URL}/session/refresh`, { method: "POST", credentials: "include" });
  });
});
