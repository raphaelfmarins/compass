import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { searchAvailableGroups } from "@/app/[locale]/admin/settings/actions";
import { renderWithIntl } from "@/test/render";
import { GroupPicker } from "./group-picker";

vi.mock("@/app/[locale]/admin/settings/actions", () => ({
  searchAvailableGroups: vi.fn(async () => [
    { email: "managers-br@varanda.example", name: "Managers BR", memberCount: 42 },
    { email: "store-ops@varanda.example", name: "Store ops", memberCount: 31 },
  ]),
}));

describe("GroupPicker", () => {
  it("shows member counts, marks enabled groups and adds the selected ones", async () => {
    const onAdd = vi.fn();
    const user = userEvent.setup();
    renderWithIntl(<GroupPicker enabled={["managers-br@varanda.example"]} onAdd={onAdd} />);

    await user.click(screen.getByRole("button", { name: "Group" }));
    expect(await screen.findByText("31 members")).toBeInTheDocument();
    expect(screen.getByText("Added")).toBeInTheDocument();
    expect(searchAvailableGroups).toHaveBeenCalledWith("");

    await user.click(screen.getByText("store-ops@varanda.example"));
    await user.click(screen.getByRole("button", { name: "Add" }));
    expect(onAdd).toHaveBeenCalledWith([{ email: "store-ops@varanda.example", name: "Store ops", memberCount: 31 }]);
    expect(screen.queryByText("31 members")).not.toBeInTheDocument();
  });
});
