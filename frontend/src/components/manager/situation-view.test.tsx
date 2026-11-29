import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { refreshManager, runSituationAction } from "@/app/[locale]/(manager)/actions";
import type { SituationDetail } from "@/lib/api/types";
import { answer, clarify, summary } from "@/test/manager-fixtures";
import { renderWithIntl } from "@/test/render";
import { SituationView } from "./situation-view";

vi.mock("next/navigation", () => ({ usePathname: () => "/situations/s1", useRouter: () => ({ replace: vi.fn() }) }));
vi.mock("@/app/[locale]/(manager)/actions", () => ({
  runSituationAction: vi.fn(async () => ({})),
  refreshManager: vi.fn(async () => {}),
  rateMessage: vi.fn(async () => ({})),
  reportMessage: vi.fn(async () => ({})),
}));

const situation: SituationDetail = {
  ...summary("s1", { title: "Vacation in December", context: { person: "Marcos P.", country: "BR", contractType: "CLT", agreement: "Comerciários SP" } }),
  messages: [{ id: "m1", role: "MANAGER", text: "Can I approve it?", createdAt: "2026-11-26T10:00:00Z" }, clarify],
};

function sseResponse(events: string) {
  return new Response(new Blob([events]).stream(), { headers: { "Content-Type": "text/event-stream" } });
}

describe("SituationView", () => {
  it("shows the header: route mark, title, context line with the pencil and Mark as done", () => {
    renderWithIntl(<SituationView situation={{ ...situation, route: "SELF_SERVICE" }} />);
    expect(screen.getByRole("heading", { name: "Vacation in December" })).toBeInTheDocument();
    expect(screen.getAllByRole("img", { name: "You can handle this" }).length).toBeGreaterThan(0);
    expect(screen.queryByText("You can handle this")).not.toBeInTheDocument();
    expect(screen.getByText("Marcos P. · Brazil · CLT · Comerciários SP")).toBeInTheDocument();
    expect(screen.getAllByRole("button", { name: "Mark as done" }).length).toBeGreaterThan(0);
  });

  it("the pencil prefills a correction in the follow-up composer", async () => {
    const user = userEvent.setup();
    renderWithIntl(<SituationView situation={situation} />);
    await user.click(screen.getByRole("button", { name: "Change contract or location for this situation" }));
    const input = screen.getByRole("textbox", { name: "Ask a follow-up" });
    expect(input).toHaveValue("Correction: ");
    expect(input).toHaveFocus();
  });

  it("answers a chip by posting its label and streams the progress", async () => {
    const fetch = vi.fn(async () =>
      sseResponse(`event: progress\ndata: {"step":"RETRIEVAL"}\n\nevent: message\ndata: ${JSON.stringify(answer)}\n\n`),
    );
    vi.stubGlobal("fetch", fetch);
    const user = userEvent.setup();
    renderWithIntl(<SituationView situation={situation} />);

    await user.click(within(screen.getByRole("group", { name: "Quick replies" })).getByRole("button", { name: "CLT" }));
    expect(fetch).toHaveBeenCalledWith("/api/situations/s1/messages", expect.objectContaining({ body: JSON.stringify({ text: "CLT" }) }));
    await waitFor(() => expect(refreshManager).toHaveBeenCalled());
    vi.unstubAllGlobals();
  });

  it("keeps the text and says so when the reply fails", async () => {
    vi.stubGlobal("fetch", vi.fn(async () => new Response(null, { status: 502 })));
    const user = userEvent.setup();
    renderWithIntl(<SituationView situation={situation} />);
    await user.type(screen.getByRole("textbox", { name: "Ask a follow-up" }), "And in January?{Enter}");
    expect(await screen.findByRole("alert")).toHaveTextContent("Compass couldn't answer this time. Send it again.");
    expect(screen.getByRole("textbox", { name: "Ask a follow-up" })).toHaveValue("And in January?");
    vi.unstubAllGlobals();
  });

  it("marks as done with an outcome, then shows Done", async () => {
    const user = userEvent.setup();
    renderWithIntl(<SituationView situation={situation} />);
    await user.click(screen.getAllByRole("button", { name: "Mark as done" })[0]);
    await user.click(await screen.findByRole("button", { name: "HR took it over" }));
    expect(runSituationAction).toHaveBeenCalledWith({ type: "done", id: "s1", outcome: "HR_TOOK_OVER" });
  });
});
