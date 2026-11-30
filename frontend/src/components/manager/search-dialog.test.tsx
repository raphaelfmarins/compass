import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { searchSituations } from "@/app/[locale]/(manager)/actions";
import { summary } from "@/test/manager-fixtures";
import { renderWithIntl } from "@/test/render";
import { SearchDialog } from "./search-dialog";

const push = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ push }) }));
vi.mock("@/app/[locale]/(manager)/actions", () => ({
  searchSituations: vi.fn(async (q: string) =>
    [summary("s1", { title: "Vacation in December" }), summary("s2", { title: "Selling vacation days", status: "DONE", outcome: "HANDLED_MYSELF" })].filter(
      (s) => !q || s.title.toLowerCase().includes(q),
    ),
  ),
}));

describe("SearchDialog", () => {
  it("shows recent situations, then matches; arrows move and Enter opens", async () => {
    const user = userEvent.setup();
    const onOpenChange = vi.fn();
    renderWithIntl(<SearchDialog open onOpenChange={onOpenChange} />);

    expect(await screen.findByRole("listbox", { name: "Recent" })).toBeInTheDocument();
    expect(await screen.findByText("Marcos P. · Brazil · CLT · Nov 20")).toBeInTheDocument();
    expect(screen.getByText("Handled it myself · Nov 20")).toBeInTheDocument();

    const input = screen.getByRole("combobox", { name: "Search situations" });
    expect(input).toHaveFocus();
    expect(input).toHaveAttribute("autocomplete", "off");
    await user.type(input, "sell");
    await waitFor(() => expect(screen.getAllByRole("option")).toHaveLength(1));
    expect(screen.getByRole("listbox", { name: "Situations" })).toBeInTheDocument();
    expect(searchSituations).toHaveBeenLastCalledWith("sell");

    await user.clear(input);
    await waitFor(() => expect(screen.getAllByRole("option")).toHaveLength(2));
    await user.keyboard("{ArrowDown}");
    expect(screen.getAllByRole("option")[1]).toHaveAttribute("aria-selected", "true");
    await user.keyboard("{Enter}");
    expect(push).toHaveBeenCalledWith("/situations/s2");
    expect(onOpenChange).toHaveBeenCalledWith(false);
  });

  it("says when nothing matches", async () => {
    const user = userEvent.setup();
    renderWithIntl(<SearchDialog open onOpenChange={() => {}} />);
    await user.type(screen.getByRole("combobox"), "zzz");
    expect(await screen.findByText("No situations match.")).toBeInTheDocument();
  });

  it("closes on Esc", async () => {
    const user = userEvent.setup();
    const onOpenChange = vi.fn();
    renderWithIntl(<SearchDialog open onOpenChange={onOpenChange} />);
    await user.keyboard("{Escape}");
    expect(onOpenChange).toHaveBeenCalledWith(false);
  });
});
