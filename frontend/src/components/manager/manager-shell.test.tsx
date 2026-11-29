import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { renderWithIntl } from "@/test/render";
import { ManagerShell } from "./manager-shell";

vi.mock("next/navigation", () => ({ usePathname: () => "/situations" }));

function renderShell() {
  return renderWithIntl(
    <ManagerShell recents={null} session={<button type="button">Ana Costa</button>} drawerAccount={null}>
      <main />
    </ManagerShell>,
  );
}

describe("ManagerShell", () => {
  it("shows short New and All labels while keeping full accessible names", () => {
    renderShell();
    const nav = screen.getByRole("navigation", { name: "Main" });

    expect(within(nav).getByRole("link", { name: "New situation" })).toHaveTextContent("New");
    expect(within(nav).getByRole("link", { name: "All situations" })).toHaveTextContent(/^All$/);
  });

  it("collapses and expands from the icon button in the account row", async () => {
    const user = userEvent.setup();
    renderShell();
    const toggle = screen.getByRole("button", { name: "Collapse or expand menu" });

    expect(toggle.parentElement).toContainElement(screen.getByRole("button", { name: "Ana Costa" }));
    expect(screen.queryByText("Collapse")).not.toBeInTheDocument();
    expect(toggle).toHaveAttribute("aria-expanded", "true");

    await user.click(toggle);
    expect(toggle).toHaveAttribute("aria-expanded", "false");
    expect(screen.getByText("New")).toHaveClass("sr-only");
  });
});
