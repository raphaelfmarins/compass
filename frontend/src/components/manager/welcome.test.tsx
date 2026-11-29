import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { savePreferences, setLanguage } from "@/app/[locale]/(manager)/actions";
import type { Me } from "@/lib/api/types";
import { locations } from "@/test/manager-fixtures";
import { renderWithIntl } from "@/test/render";
import { PreferencesForm } from "./preferences-form";
import { Welcome } from "./welcome";

const refresh = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ refresh }) }));
vi.mock("@/app/[locale]/(manager)/actions", () => ({
  setLanguage: vi.fn(async () => {}),
  savePreferences: vi.fn(async () => ({})),
}));

const me: Me = { name: "Ana Costa", email: "ana@varanda.example", status: "INVITED", onboarded: false, companyName: "Varanda Retail Group" };

async function chooseState(user: ReturnType<typeof userEvent.setup>, name: string) {
  await user.click(screen.getByRole("combobox", { name: "State" }));
  await user.click(await screen.findByRole("option", { name }));
}

describe("Welcome", () => {
  it("walks Language → Location → Ready, saving each step", async () => {
    const user = userEvent.setup();
    renderWithIntl(<Welcome me={me} locations={locations} />);
    expect(screen.getByRole("heading", { name: "Welcome, Ana" })).toBeInTheDocument();
    expect(screen.getByText(/Varanda Retail Group's policies/)).toBeInTheDocument();

    const steps = within(screen.getByRole("list", { name: "Set up your account" })).getAllByRole("listitem");
    expect(steps[0]).toHaveAttribute("aria-current", "step");
    await user.click(screen.getByRole("button", { name: "Português" }));
    expect(setLanguage).toHaveBeenCalledWith("pt-BR");
    expect(screen.getByText("Português (Brasil)")).toBeInTheDocument();

    const country = within(screen.getByRole("radiogroup", { name: "Country" }));
    await user.click(country.getByRole("radio", { name: "France" }));
    expect(country.getByRole("radio", { name: "France" })).toHaveAttribute("aria-checked", "true");
    expect(screen.getByRole("button", { name: "Continue" })).toBeDisabled();
    await chooseState(user, "Auvergne-Rhône-Alpes");
    await user.click(screen.getByRole("button", { name: "Continue" }));
    expect(savePreferences).toHaveBeenCalledWith({ language: "pt-BR", location: "FR-ARA" });

    expect(await screen.findByText("Only you can see your situations.")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Privacy" })).toHaveAttribute("href", "/preferences#privacy");
    expect(screen.getByRole("link", { name: "Ask your first situation" })).toHaveAttribute("href", "/");
    expect(screen.getByText("Auvergne-Rhône-Alpes, France")).toBeInTheDocument();
  });

  it("goes back to a step with Change", async () => {
    const user = userEvent.setup();
    renderWithIntl(<Welcome me={{ ...me, companyName: undefined }} locations={locations} />);
    expect(screen.getByText(/your company's policies/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "English" }));
    await user.click(screen.getByRole("button", { name: "Change" }));
    expect(screen.getByRole("button", { name: "Français" })).toBeInTheDocument();
  });
});

describe("PreferencesForm", () => {
  it("saves language and location, then re-renders in the new language", async () => {
    const user = userEvent.setup();
    renderWithIntl(<PreferencesForm me={{ ...me, onboarded: true, language: "en-US", location: "BR-SP" }} locations={locations} />);
    expect(screen.getByRole("radio", { name: /English \(US\)/ })).toHaveAttribute("aria-checked", "true");
    expect(screen.getByText("11/26/2026 · 2:30 PM")).toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: "State" })).toHaveTextContent("São Paulo");

    await user.click(screen.getByRole("radio", { name: /Français \(France\)/ }));
    await user.click(screen.getByRole("button", { name: "Save" }));
    expect(savePreferences).toHaveBeenCalledWith({ language: "fr-FR", location: "BR-SP" });
    expect(await screen.findByText("Saved")).toBeInTheDocument();
    expect(refresh).toHaveBeenCalled();
  });

  it("says when saving fails", async () => {
    vi.mocked(savePreferences).mockResolvedValueOnce({ error: "boom" });
    const user = userEvent.setup();
    renderWithIntl(<PreferencesForm me={{ ...me, onboarded: true, language: "en-US", location: "BR-SP" }} locations={locations} />);
    await user.click(screen.getByRole("button", { name: "Save" }));
    expect(await screen.findByText("Something went wrong. Try again.")).toBeInTheDocument();
  });
});
