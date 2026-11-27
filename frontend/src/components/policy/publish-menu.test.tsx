import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { publishDraft } from "@/app/admin/policy/actions";
import { renderWithIntl } from "@/test/render";
import { PublishMenu } from "./publish-menu";

vi.mock("@/app/admin/policy/actions", () => ({
  publishDraft: vi.fn(async () => ({})),
  discardDraft: vi.fn(async () => ({})),
}));

describe("PublishMenu", () => {
  it("is disabled until every file is processed", () => {
    renderWithIntl(<PublishMenu countries={["BR", "FR", "US"]} canPublish={false} />);
    const publish = screen.getByRole("button", { name: "Publish" });
    expect(publish).toBeDisabled();
    expect(publish).toHaveAttribute("title", "Available when all files are processed");
  });

  it("lists every country with Now by default and publishes now", async () => {
    const user = userEvent.setup();
    renderWithIntl(<PublishMenu countries={["BR", "FR", "US"]} canPublish />);

    await user.click(screen.getByRole("button", { name: "Publish" }));
    const dialog = await screen.findByRole("dialog", { name: "Publish this policy?" });
    const when = within(dialog).getByRole("group", { name: "When" });
    expect(within(when).getByRole("button", { name: "Brazil date: Now" })).toBeInTheDocument();
    expect(within(when).getByRole("button", { name: "France date: Now" })).toBeInTheDocument();
    expect(within(when).getByRole("button", { name: "United States date: Now" })).toBeInTheDocument();

    await user.click(within(dialog).getByRole("button", { name: "Publish policy" }));
    expect(publishDraft).toHaveBeenCalledWith({ BR: null, FR: null, US: null });
  });

  it("summarises the changes vs live", async () => {
    const user = userEvent.setup();
    renderWithIntl(<PublishMenu countries={["BR"]} canPublish changes={{ added: 3, changed: 2, removed: 1 }} />);

    await user.click(screen.getByRole("button", { name: "Publish" }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByText("+3 added")).toBeInTheDocument();
    expect(within(dialog).getByText("2 changed")).toBeInTheDocument();
    expect(within(dialog).getByText("1 removed")).toBeInTheDocument();
  });

  it("shows publishing at once and rolls back with an error when publishing fails", async () => {
    let fail!: () => void;
    vi.mocked(publishDraft).mockImplementationOnce(() => new Promise((resolve) => (fail = () => resolve({ error: "409" }))));
    const user = userEvent.setup();
    renderWithIntl(<PublishMenu countries={["BR"]} canPublish />);

    await user.click(screen.getByRole("button", { name: "Publish" }));
    await user.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Publish policy" }));
    expect(screen.getByRole("button", { name: "Publishing…" })).toBeDisabled();

    fail();
    expect(await screen.findByRole("alert")).toHaveTextContent("Something went wrong. Try again.");
    expect(await screen.findByRole("button", { name: "Publish" })).toBeEnabled();
  });

  it("offers Discard in the dropdown", async () => {
    const user = userEvent.setup();
    renderWithIntl(<PublishMenu countries={["BR"]} canPublish />);

    await user.click(screen.getByRole("button", { name: "More publish options" }));
    await user.click(await screen.findByRole("menuitem", { name: "Discard draft" }));
    expect(await screen.findByRole("dialog", { name: "Discard this draft?" })).toBeInTheDocument();
  });
});
