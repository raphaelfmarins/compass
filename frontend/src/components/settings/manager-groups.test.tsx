import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { disableManagerGroup, enableManagerGroups } from "@/app/[locale]/admin/settings/actions";
import type { ManagerGroup } from "@/lib/api/types";
import { renderWithIntl } from "@/test/render";
import { ManagerGroups } from "./manager-groups";

vi.mock("@/app/[locale]/admin/settings/actions", () => ({
  disableManagerGroup: vi.fn(async () => ({})),
  enableManagerGroups: vi.fn(async () => ({})),
  searchAvailableGroups: vi.fn(async () => [{ email: "store-ops@varanda.example", name: "store-ops@varanda.example", memberCount: 31 }]),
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

  it("hides a disabled group at once and brings it back when disabling fails", async () => {
    let fail!: () => void;
    vi.mocked(disableManagerGroup).mockImplementationOnce(() => new Promise((resolve) => (fail = () => resolve({ error: "500" }))));
    const user = userEvent.setup();
    renderWithIntl(<ManagerGroups groups={groups.slice(0, 2)} />);

    await user.click(screen.getByRole("button", { name: "Remove managers-br" }));
    expect(screen.queryByText("managers-br")).not.toBeInTheDocument();
    expect(disableManagerGroup).toHaveBeenCalledWith("managers-br@varanda.example");

    fail();
    expect(await screen.findByRole("alert")).toHaveTextContent("Something went wrong. Try again.");
    expect(await screen.findByText("managers-br")).toBeInTheDocument();
  });

  it("shows an enabled group at once and removes it when enabling fails", async () => {
    let fail!: () => void;
    vi.mocked(enableManagerGroups).mockImplementationOnce(() => new Promise((resolve) => (fail = () => resolve({ error: "500" }))));
    const user = userEvent.setup();
    renderWithIntl(<ManagerGroups groups={groups.slice(0, 1)} />);

    await user.click(screen.getByRole("button", { name: "Group" }));
    await user.click(await screen.findByText("store-ops@varanda.example"));
    await user.click(screen.getByRole("button", { name: "Add" }));
    expect(screen.getByText("store-ops")).toBeInTheDocument();
    expect(enableManagerGroups).toHaveBeenCalledWith(["store-ops@varanda.example"]);

    fail();
    expect(await screen.findByRole("alert")).toHaveTextContent("Something went wrong. Try again.");
    await waitFor(() => expect(screen.queryByText("store-ops")).not.toBeInTheDocument());
  });
});
