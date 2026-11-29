import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { runSituationAction } from "@/app/[locale]/(manager)/actions";
import { summary } from "@/test/manager-fixtures";
import { renderWithIntl } from "@/test/render";
import { Recents } from "./recents";

const replace = vi.fn();
vi.mock("next/navigation", () => ({
  usePathname: () => "/situations/s1",
  useRouter: () => ({ replace, push: vi.fn(), refresh: vi.fn() }),
}));
vi.mock("@/app/[locale]/(manager)/actions", () => ({ runSituationAction: vi.fn(async () => ({})) }));

const situations = [
  summary("s1", { title: "Vacation in December", lastActivityAt: "2026-11-25T10:00:00Z" }),
  summary("s2", { title: "Return after sick leave", route: "HR_ESCALATION", pinned: true }),
  summary("s3", { title: "Holiday shift swap" }),
  summary("s4", { title: "Selling vacation days" }),
  summary("s5", { title: "Overtime on inventory day", lastActivityAt: "2026-11-01T10:00:00Z" }),
  summary("d1", { title: "Done one", status: "DONE", group: "DONE" }),
];

const titles = () => screen.getAllByRole("listitem").map((item) => within(item).getByRole("link").textContent);

describe("Recents", () => {
  beforeEach(() => vi.mocked(runSituationAction).mockClear());

  it("lists four open situations, pinned first, with route labels and the current one marked", () => {
    renderWithIntl(<Recents situations={situations} />);
    expect(titles()).toEqual(["Return after sick leave", "Vacation in December", "Holiday shift swap", "Selling vacation days"]);
    expect(screen.getAllByRole("img", { name: "HR involved" })).toHaveLength(1);
    expect(screen.getByRole("img", { name: "Pinned" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Vacation in December/ })).toHaveAttribute("aria-current", "page");
  });

  it("says where situations will show when there are none", () => {
    renderWithIntl(<Recents situations={[]} />);
    expect(screen.getByText("Your situations will show here.")).toBeInTheDocument();
  });

  it("pins from the … menu at once", async () => {
    const user = userEvent.setup();
    renderWithIntl(<Recents situations={situations} />);
    const row = screen.getAllByRole("listitem")[2];
    await user.click(within(row).getByRole("button", { name: "More actions" }));
    await user.click(await screen.findByRole("menuitem", { name: "Pin" }));
    expect(runSituationAction).toHaveBeenCalledWith({ type: "pin", id: "s3", pinned: true });
  });

  it("renames through a dialog", async () => {
    const user = userEvent.setup();
    renderWithIntl(<Recents situations={situations} />);
    await user.click(within(screen.getAllByRole("listitem")[2]).getByRole("button", { name: "More actions" }));
    await user.click(await screen.findByRole("menuitem", { name: "Rename" }));
    const field = await screen.findByRole("textbox", { name: "Name" });
    await user.clear(field);
    await user.type(field, "Shift swap{Enter}");
    expect(runSituationAction).toHaveBeenCalledWith({ type: "rename", id: "s3", title: "Shift swap" });
  });

  it("marks as done with a one-tap outcome", async () => {
    const user = userEvent.setup();
    renderWithIntl(<Recents situations={situations} />);
    await user.click(within(screen.getAllByRole("listitem")[2]).getByRole("button", { name: "More actions" }));
    await user.click(await screen.findByRole("menuitem", { name: "Mark as done" }));
    const dialog = await screen.findByRole("dialog", { name: "Mark as done" });
    expect(within(dialog).getAllByRole("button").map((b) => b.textContent)).toEqual([
      "Handled it myself",
      "Aligned with HR",
      "HR took it over",
      "No outcome",
      "Cancel",
    ]);
    await user.click(within(dialog).getByRole("button", { name: "Aligned with HR" }));
    expect(runSituationAction).toHaveBeenCalledWith({ type: "done", id: "s3", outcome: "ALIGNED_WITH_HR" });
  });

  it("deletes after confirming and leaves the open situation", async () => {
    const user = userEvent.setup();
    renderWithIntl(<Recents situations={situations} />);
    await user.click(within(screen.getAllByRole("listitem")[1]).getByRole("button", { name: "More actions" }));
    await user.click(await screen.findByRole("menuitem", { name: "Delete" }));
    const dialog = await screen.findByRole("dialog", { name: "Delete this situation?" });
    expect(dialog).toHaveTextContent("This can't be undone.");
    await user.click(within(dialog).getByRole("button", { name: "Delete" }));
    expect(runSituationAction).toHaveBeenCalledWith({ type: "delete", id: "s1" });
    await waitFor(() => expect(replace).toHaveBeenCalledWith("/"));
  });

  it("shows an error when the action fails", async () => {
    vi.mocked(runSituationAction).mockResolvedValueOnce({ error: "boom" });
    const user = userEvent.setup();
    renderWithIntl(<Recents situations={situations} />);
    await user.click(within(screen.getAllByRole("listitem")[0]).getByRole("button", { name: "More actions" }));
    await user.click(await screen.findByRole("menuitem", { name: "Unpin" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Something went wrong. Try again.");
  });
});
