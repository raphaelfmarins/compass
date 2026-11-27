import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import type { ManagerGroup } from "@/lib/api/types";
import { renderWithIntl } from "@/test/render";
import { ManagerGroups } from "./manager-groups";

vi.mock("@/app/admin/settings/actions", () => ({
  disableManagerGroup: vi.fn(async () => ({})),
  enableManagerGroups: vi.fn(async () => ({})),
  searchAvailableGroups: vi.fn(async () => []),
}));

const groups: ManagerGroup[] = ["br", "fr", "us", "sp", "rj", "lyon", "paris", "tx"].map((suffix, index) => ({
  email: `managers-${suffix}@varanda.example`,
  name: `managers-${suffix}@varanda.example`,
  memberCount: index + 1,
}));

describe("ManagerGroups", () => {
  it("shows names without domain, member count and the full address as tooltip", () => {
    renderWithIntl(<ManagerGroups groups={groups} />);
    const chip = screen.getByText("managers-br").closest("span")!;
    expect(chip).toHaveAttribute("title", "managers-br@varanda.example");
    expect(chip).toHaveTextContent("· 1");
    expect(screen.getByRole("button", { name: "Remove managers-br" })).toBeInTheDocument();
  });

  it("expands and collapses extra chips", async () => {
    const user = userEvent.setup();
    renderWithIntl(<ManagerGroups groups={groups} />);

    expect(screen.queryByText("managers-tx")).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "+3 more" }));
    expect(screen.getByText("managers-tx")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Show less" }));
    expect(screen.queryByText("managers-tx")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "+3 more" })).toBeInTheDocument();
  });
});
