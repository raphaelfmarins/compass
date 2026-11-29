import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { renderWithIntl } from "@/test/render";
import { AdminNav } from "./admin-nav";

vi.mock("next/navigation", () => ({ usePathname: () => "/admin/policy" }));

describe("AdminNav", () => {
  it("collapses and expands from the icon button in the account row", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AdminNav session={<button type="button">Helena Souza</button>} />);
    const nav = screen.getByRole("navigation", { name: "Compass Admin" });
    const toggle = screen.getByRole("button", { name: "Collapse or expand menu" });

    expect(toggle.parentElement).toContainElement(screen.getByRole("button", { name: "Helena Souza" }));
    expect(toggle).toHaveAttribute("aria-expanded", "true");

    await user.click(toggle);
    expect(nav).toHaveAttribute("data-collapsed", "true");
    expect(toggle).toHaveAttribute("aria-expanded", "false");
  });
});
