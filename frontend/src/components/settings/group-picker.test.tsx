import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { enableManagerGroups, searchAvailableGroups } from "@/app/admin/settings/actions";
import { renderWithIntl } from "@/test/render";
import { GroupPicker } from "./group-picker";

vi.mock("@/app/admin/settings/actions", () => ({
  enableManagerGroups: vi.fn(async () => ({})),
  searchAvailableGroups: vi.fn(async () => [
    { email: "managers-br@varanda.example", name: "Managers BR", memberCount: 42 },
    { email: "store-ops@varanda.example", name: "Store ops", memberCount: 31 },
  ]),
}));

describe("GroupPicker", () => {
  it("shows member counts, marks enabled groups and adds the selected ones", async () => {
    const user = userEvent.setup();
    renderWithIntl(<GroupPicker enabled={["managers-br@varanda.example"]} />);

    await user.click(screen.getByRole("button", { name: "Group" }));
    expect(await screen.findByText("31 members")).toBeInTheDocument();
    expect(screen.getByText("Added")).toBeInTheDocument();
    expect(searchAvailableGroups).toHaveBeenCalledWith("");

    await user.click(screen.getByText("store-ops@varanda.example"));
    await user.click(screen.getByRole("button", { name: "Add" }));
    expect(enableManagerGroups).toHaveBeenCalledWith(["store-ops@varanda.example"]);
  });
});
