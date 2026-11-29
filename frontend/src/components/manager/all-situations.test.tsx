import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { loadSituations, runSituationAction, searchSituations } from "@/app/[locale]/(manager)/actions";
import type { SituationPage } from "@/lib/api/types";
import { summary } from "@/test/manager-fixtures";
import { renderWithIntl } from "@/test/render";
import { AllSituations } from "./all-situations";

vi.mock("next/navigation", () => ({ usePathname: () => "/situations", useRouter: () => ({ replace: vi.fn() }) }));
vi.mock("@/app/[locale]/(manager)/actions", () => ({
  runSituationAction: vi.fn(async () => ({})),
  searchSituations: vi.fn(async () => [summary("x1", { title: "Found it" })]),
  loadSituations: vi.fn(async () => ({ items: [summary("p2", { title: "From page two", lastActivityAt: "2026-10-01T10:00:00Z" })], total: 3, counts })),
}));

const counts = { all: 3, selfService: 2, hrAlignment: 0, hrEscalation: 1 };
const page: SituationPage = {
  items: [
    summary("s1", { title: "Return after sick leave", pinned: true, group: "PINNED", route: "HR_ESCALATION" }),
    summary("s2", { title: "Vacation in December" }),
    summary("d1", { title: "Repeated late arrivals", status: "DONE", group: "DONE", outcome: "HANDLED_MYSELF" }),
  ],
  nextCursor: "20",
  total: 3,
  counts,
};

const section = (name: string) => screen.getByRole("heading", { name }).closest("section")!;

describe("AllSituations", () => {
  it("shows the search above the route tabs, then Pinned, Open and Done", () => {
    renderWithIntl(<AllSituations page={page} />);
    const tabs = within(screen.getByRole("navigation", { name: "Route" })).getAllByRole("link");
    expect(tabs.map((tab) => tab.textContent)).toEqual(["All3", "You can handle this2", "Align with HR0", "HR involved1"]);
    expect(tabs[0]).toHaveAttribute("aria-current", "page");
    expect(tabs[3]).toHaveAttribute("href", "/situations?route=HR_ESCALATION");
    expect(within(section("Pinned")).getByText("Return after sick leave")).toBeInTheDocument();
    expect(within(section("Open")).getByText("Vacation in December")).toBeInTheDocument();
    expect(within(section("Done")).getByText(/Handled it myself ·/)).toBeInTheDocument();
    expect(screen.getByText("Showing 3 of 3")).toBeInTheDocument();
  });

  it("pins from the row shortcut, moving the row to Pinned at once", async () => {
    // The API has not answered yet: the row shows the optimistic state.
    vi.mocked(runSituationAction).mockReturnValueOnce(new Promise(() => {}));
    const user = userEvent.setup();
    renderWithIntl(<AllSituations page={page} />);
    await user.click(within(section("Open")).getByRole("button", { name: "Pin" }));
    expect(runSituationAction).toHaveBeenCalledWith({ type: "pin", id: "s2", pinned: true });
    await waitFor(() => expect(within(section("Pinned")).getByText("Vacation in December")).toBeInTheDocument());
  });

  it("reopens a done situation from its shortcut", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AllSituations page={page} />);
    await user.click(within(section("Done")).getByRole("button", { name: "Reopen" }));
    expect(runSituationAction).toHaveBeenCalledWith({ type: "reopen", id: "d1" });
  });

  it("opens Mark as done from the row shortcut", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AllSituations page={page} />);
    await user.click(within(section("Open")).getByRole("button", { name: "Mark as done" }));
    expect(await screen.findByRole("dialog", { name: "Mark as done" })).toBeInTheDocument();
  });

  it("loads the next page", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AllSituations page={page} route="SELF_SERVICE" />);
    await user.click(screen.getByRole("button", { name: "Load more" }));
    expect(loadSituations).toHaveBeenCalledWith("SELF_SERVICE", "20");
    expect(await screen.findByText("From page two")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Load more" })).not.toBeInTheDocument();
  });

  it("searches as the manager types", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AllSituations page={page} />);
    await user.type(screen.getByRole("searchbox", { name: "Search situations" }), "found");
    expect(await screen.findByText("Found it")).toBeInTheDocument();
    expect(searchSituations).toHaveBeenCalledWith("found");
    expect(screen.queryByText("Vacation in December")).not.toBeInTheDocument();
  });

  it("says when there are no situations", () => {
    renderWithIntl(<AllSituations page={{ items: [], total: 0, counts: { all: 0, selfService: 0, hrAlignment: 0, hrEscalation: 0 } }} />);
    expect(screen.getByText("No situations yet.")).toBeInTheDocument();
  });
});
