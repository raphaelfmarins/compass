import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { answer } from "@/test/manager-fixtures";
import { renderWithIntl } from "@/test/render";
import { PreviewChat } from "./preview-chat";

describe("PreviewChat", () => {
  it("asks the location with chips, then previews statelessly with Copy only", async () => {
    const fetch = vi.fn(async () => Response.json(answer));
    vi.stubGlobal("fetch", fetch);
    const user = userEvent.setup();
    renderWithIntl(<PreviewChat
        versionId="v3"
        versionLabel="Draft"
        closeHref="/admin/policy?v=v3"
        locations={[
          { location: "BR-SP", label: "Brazil · São Paulo" },
          { location: "FR-ARA", label: "France · Auvergne-Rhône-Alpes" },
        ]}
      />);

    expect(screen.getByText("Preview · Draft")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Close" })).toHaveAttribute("href", "/admin/policy?v=v3");
    expect(screen.getByText("Which location do you want to test as?")).toBeInTheDocument();
    await user.click(within(screen.getByRole("group", { name: "Quick replies" })).getByRole("button", { name: "Brazil · São Paulo" }));
    expect(screen.getAllByText("Brazil · São Paulo")).toHaveLength(2);

    await user.type(screen.getByRole("textbox", { name: "Ask a follow-up" }), "Can I approve it?{Enter}");
    await waitFor(() => expect(screen.getByText(answer.verdict!)).toBeInTheDocument());
    expect(fetch).toHaveBeenCalledWith("/api/preview/v3", expect.objectContaining({ method: "POST" }));
    const calls = fetch.mock.calls as unknown as [string, RequestInit][];
    expect(JSON.parse(calls[0][1].body as string)).toEqual({ location: "BR-SP", language: "en-US", text: "Can I approve it?", history: [] });
    const source = screen.getByRole("link", { name: "Temporary Staff, Brazil · §4" });
    expect(source).toHaveAttribute("href", "/admin/policy/source?file=f1&section=4");
    expect(source).toHaveAttribute("target", "_blank");
    expect(screen.queryByRole("button", { name: "Good response" })).not.toBeInTheDocument();

    await user.type(screen.getByRole("textbox", { name: "Ask a follow-up" }), "And for apprentices?{Enter}");
    await waitFor(() => expect(fetch).toHaveBeenCalledTimes(2));
    expect(JSON.parse(calls[1][1].body as string).history).toEqual([
      { role: "MANAGER", text: "Can I approve it?" },
      { role: "ASSISTANT", text: expect.stringContaining("Keep Carla's current schedule") },
    ]);
    vi.unstubAllGlobals();
  });
});
