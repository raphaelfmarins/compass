import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { switchApp } from "@/app/[locale]/actions";
import { renderWithIntl } from "@/test/render";
import { AccountMenu, AccountSheet } from "./account-menu";
import { NavCollapsedContext } from "./nav-collapsed";

vi.mock("@/app/[locale]/actions", () => ({ switchApp: vi.fn(async () => undefined) }));

const AUTH_URL = "https://auth.vox-a.ai";
const ACCOUNT = { name: "Helena Souza", email: "helena@varanda.example" };

describe("AccountMenu", () => {
  it("shows the avatar and name, and opens a menu with the email and Sign out", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AccountMenu account={ACCOUNT} authUrl={AUTH_URL} />);

    const trigger = screen.getByRole("button", { name: "Helena Souza" });
    expect(trigger).toHaveTextContent("HS");
    expect(trigger).toHaveAttribute("aria-haspopup", "menu");

    await user.click(trigger);
    const menu = await screen.findByRole("menu");
    expect(within(menu).getByText("helena@varanda.example")).toBeInTheDocument();
    expect(within(menu).getByRole("menuitem", { name: "Sign out" })).toBeInTheDocument();
  });

  it("opens from the keyboard with focus on Sign out", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AccountMenu account={ACCOUNT} authUrl={AUTH_URL} />);

    screen.getByRole("button", { name: "Helena Souza" }).focus();
    await user.keyboard("{Enter}");

    expect(await screen.findByRole("menuitem", { name: "Sign out" })).toHaveFocus();
  });

  it("closes on Esc and returns focus to the trigger", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AccountMenu account={ACCOUNT} authUrl={AUTH_URL} />);
    const trigger = screen.getByRole("button", { name: "Helena Souza" });

    await user.click(trigger);
    await screen.findByRole("menu");
    await user.keyboard("{Escape}");

    expect(screen.queryByRole("menu")).not.toBeInTheDocument();
    expect(trigger).toHaveFocus();
  });

  it("shows only the avatar when the sidebar is collapsed, and a 240px menu", async () => {
    const user = userEvent.setup();
    renderWithIntl(
      <NavCollapsedContext value>
        <AccountMenu account={ACCOUNT} authUrl={AUTH_URL} />
      </NavCollapsedContext>,
    );

    const trigger = screen.getByRole("button", { name: "Helena Souza" });
    expect(screen.getByText("Helena Souza")).toHaveClass("sr-only");
    await user.click(trigger);
    expect(await screen.findByRole("menu")).toHaveClass("w-60");
  });

  it("signs out with the current page as return address", async () => {
    const user = userEvent.setup();
    const submit = vi.fn((event: SubmitEvent) => event.preventDefault());
    document.addEventListener("submit", submit);
    renderWithIntl(<AccountMenu account={ACCOUNT} authUrl={AUTH_URL} />);

    await user.click(screen.getByRole("button", { name: "Helena Souza" }));
    const item = await screen.findByRole("menuitem", { name: "Sign out" });
    const form = item.closest("form")!;
    await user.click(item);

    expect(submit).toHaveBeenCalled();
    expect((form.elements.namedItem("returnTo") as HTMLInputElement).value).toBe(location.href);
    document.removeEventListener("submit", submit);
  });
});

describe("AccountSheet", () => {
  it("opens from the header avatar with the account, Sign out and Close", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AccountSheet account={ACCOUNT} authUrl={AUTH_URL} />);

    await user.click(screen.getByRole("button", { name: "Account" }));
    const sheet = await screen.findByRole("dialog", { name: "Account" });
    expect(within(sheet).getByText("Helena Souza")).toBeInTheDocument();
    expect(within(sheet).getByText("helena@varanda.example")).toBeInTheDocument();
    expect(within(sheet).getByRole("button", { name: "Sign out" }).closest("form")).toHaveAttribute(
      "action",
      `${AUTH_URL}/session/signout`,
    );

    await user.click(within(sheet).getByRole("button", { name: "Close" }));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });

  it("links to Preferences above Sign out when given", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AccountSheet account={ACCOUNT} authUrl={AUTH_URL} preferencesHref="/admin/preferences" />);

    await user.click(screen.getByRole("button", { name: "Account" }));
    const sheet = await screen.findByRole("dialog", { name: "Account" });
    const preferences = within(sheet).getByRole("link", { name: "Preferences" });
    expect(preferences).toHaveAttribute("href", "/admin/preferences");
    expect(preferences.compareDocumentPosition(within(sheet).getByRole("button", { name: "Sign out" }))).toBe(
      Node.DOCUMENT_POSITION_FOLLOWING,
    );
  });
});

describe("App switch", () => {
  beforeEach(() => vi.mocked(switchApp).mockClear());

  it("is not in the menu without a current app (a single role)", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AccountMenu account={ACCOUNT} authUrl={AUTH_URL} preferencesHref="/preferences" />);

    await user.click(screen.getByRole("button", { name: "Helena Souza" }));
    await screen.findByRole("menu");
    expect(screen.queryByRole("group", { name: "App" })).not.toBeInTheDocument();
    expect(screen.queryByRole("menuitemradio")).not.toBeInTheDocument();
  });

  it("marks the current app after the identity and before Preferences", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AccountMenu account={ACCOUNT} authUrl={AUTH_URL} preferencesHref="/admin/preferences" currentApp="admin" />);

    await user.click(screen.getByRole("button", { name: "Helena Souza" }));
    const group = await screen.findByRole("group", { name: "App" });
    const admin = within(group).getByRole("menuitemradio", { name: "Admin" });
    const manager = within(group).getByRole("menuitemradio", { name: "Manager" });
    expect(admin).toHaveAttribute("aria-checked", "true");
    expect(admin).toHaveClass("bg-accent", "font-semibold");
    expect(manager).toHaveAttribute("aria-checked", "false");
    expect(manager).toHaveClass("text-secondary-foreground");
    expect(screen.getByText("helena@varanda.example").compareDocumentPosition(group)).toBe(Node.DOCUMENT_POSITION_FOLLOWING);
    expect(group.compareDocumentPosition(screen.getByRole("menuitem", { name: "Preferences" }))).toBe(
      Node.DOCUMENT_POSITION_FOLLOWING,
    );
  });

  it("opens the other app and ignores the current one", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AccountMenu account={ACCOUNT} authUrl={AUTH_URL} currentApp="admin" />);

    await user.click(screen.getByRole("button", { name: "Helena Souza" }));
    await user.click(await screen.findByRole("menuitemradio", { name: "Admin" }));
    expect(switchApp).not.toHaveBeenCalled();

    await user.click(screen.getByRole("button", { name: "Helena Souza" }));
    await user.click(await screen.findByRole("menuitemradio", { name: "Manager" }));
    expect(switchApp).toHaveBeenCalledWith("manager");
  });

  it("opens Admin from the Manager app", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AccountMenu account={ACCOUNT} authUrl={AUTH_URL} currentApp="manager" />);

    await user.click(screen.getByRole("button", { name: "Helena Souza" }));
    expect(await screen.findByRole("menuitemradio", { name: "Manager" })).toHaveAttribute("aria-checked", "true");
    await user.click(screen.getByRole("menuitemradio", { name: "Admin" }));
    expect(switchApp).toHaveBeenCalledWith("admin");
  });

  it("is not in the sheet without a current app", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AccountSheet account={ACCOUNT} authUrl={AUTH_URL} />);

    await user.click(screen.getByRole("button", { name: "Account" }));
    await screen.findByRole("dialog", { name: "Account" });
    expect(screen.queryByRole("radiogroup")).not.toBeInTheDocument();
  });

  it("switches from the sheet, with the current app checked", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AccountSheet account={ACCOUNT} authUrl={AUTH_URL} preferencesHref="/admin/preferences" currentApp="admin" />);

    await user.click(screen.getByRole("button", { name: "Account" }));
    const group = within(await screen.findByRole("dialog", { name: "Account" })).getByRole("radiogroup", { name: "App" });
    const admin = within(group).getByRole("radio", { name: "Admin" });
    expect(admin).toHaveAttribute("aria-checked", "true");
    expect(admin).toHaveClass("bg-accent");
    expect(within(group).getByRole("radio", { name: "Manager" })).toHaveAttribute("aria-checked", "false");
    expect(group.compareDocumentPosition(screen.getByRole("link", { name: "Preferences" }))).toBe(Node.DOCUMENT_POSITION_FOLLOWING);

    await user.click(admin);
    expect(switchApp).not.toHaveBeenCalled();
    await user.click(within(group).getByRole("radio", { name: "Manager" }));
    expect(switchApp).toHaveBeenCalledWith("manager");
  });
});

describe("AccountMenu preferences", () => {
  it("links to Preferences when given", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AccountMenu account={ACCOUNT} authUrl={AUTH_URL} preferencesHref="/admin/preferences" />);

    await user.click(screen.getByRole("button", { name: "Helena Souza" }));
    expect(await screen.findByRole("menuitem", { name: "Preferences" })).toHaveAttribute("href", "/admin/preferences");
  });
});
