import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { saveAdminLanguage } from "@/app/[locale]/admin/preferences/actions";
import { renderWithIntl } from "@/test/render";
import { AdminPreferences } from "./admin-preferences";

vi.mock("@/app/[locale]/admin/preferences/actions", () => ({ saveAdminLanguage: vi.fn(async () => ({})) }));

describe("AdminPreferences", () => {
  it("starts on the current language, with a date and time sample per language", () => {
    renderWithIntl(<AdminPreferences />);

    const group = screen.getByRole("radiogroup", { name: "Language" });
    expect(group).toBeInTheDocument();
    expect(screen.getByRole("radio", { name: /English \(US\)/ })).toHaveAttribute("aria-checked", "true");
    expect(screen.getByRole("radio", { name: /Português \(Brasil\)/ })).toHaveTextContent("26/11/2026 · 14:30");
    expect(screen.getByText("Policy files and rules stay in their original language.")).toBeInTheDocument();
  });

  it("saves the chosen language", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AdminPreferences />);

    await user.click(screen.getByRole("radio", { name: /Français \(France\)/ }));
    await user.click(screen.getByRole("button", { name: "Save" }));

    expect(saveAdminLanguage).toHaveBeenCalledWith("fr-FR");
  });

  it("shows an error when saving fails", async () => {
    const user = userEvent.setup();
    vi.mocked(saveAdminLanguage).mockResolvedValueOnce({ error: "500" });
    renderWithIntl(<AdminPreferences />);

    await user.click(screen.getByRole("button", { name: "Save" }));

    expect(await screen.findByRole("status")).toHaveTextContent("Something went wrong. Try again.");
  });
});
