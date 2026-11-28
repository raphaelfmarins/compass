import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { renderWithIntl } from "@/test/render";
import { SessionControls } from "./session-controls";

vi.mock("next/navigation", () => ({
  usePathname: () => "/admin/policy",
  useSearchParams: () => new URLSearchParams(),
}));

const AUTH_URL = "https://auth.vox-a.ai";
const ACCOUNT = { name: "Helena Souza", email: "helena@varanda.example" };

describe("SessionControls", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("signs out from the account menu with a top-level POST to the auth service", async () => {
    const user = userEvent.setup();
    renderWithIntl(<SessionControls authUrl={AUTH_URL} account={ACCOUNT} />);

    await user.click(await screen.findByRole("button", { name: "Helena Souza" }));
    const form = (await screen.findByRole("menuitem", { name: "Sign out" })).closest("form")!;
    expect(form).toHaveAttribute("method", "post");
    expect(form).toHaveAttribute("action", `${AUTH_URL}/session/signout`);
  });

  it("shows the no-access screen when the refresh reports revoked access", async () => {
    const fetchMock = vi.fn(async () => new Response(JSON.stringify({ error: "access_revoked" }), { status: 403 }));
    vi.stubGlobal("fetch", fetchMock);
    renderWithIntl(<SessionControls authUrl={AUTH_URL} account={ACCOUNT} expiresAt={Date.now() / 1000} />);

    expect(await screen.findByRole("alert")).toHaveTextContent("You no longer have access to Compass. Talk to your admin.");
    expect(screen.getByRole("link", { name: "Sign in with another account" })).toHaveAttribute("href", `${AUTH_URL}/sign-in`);
    expect(fetchMock).toHaveBeenCalledWith(`${AUTH_URL}/session/refresh`, { method: "POST", credentials: "include" });
  });
});
