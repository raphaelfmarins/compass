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
    expect(publishDraft).toHaveBeenCalledWith({ BR: null, FR: null, US: null }, undefined);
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

  it("stays disabled while a file is blocked, with a hover hint", () => {
    renderWithIntl(<PublishMenu countries={["BR"]} canPublish={false} blockedFiles={1} />);
    const publish = screen.getByRole("button", { name: "Publish" });
    expect(publish).toBeDisabled();
    expect(publish).toHaveAttribute("title", "Remove or replace blocked files to publish");
  });

  describe("with a coverage gap", () => {
    const gap = { missingCountries: ["BR" as const], previousContact: "Email people-care@varanda.example." };

    async function openDialog(withPrevious = true) {
      const user = userEvent.setup();
      renderWithIntl(
        <PublishMenu
          countries={["BR"]}
          canPublish
          gap={withPrevious ? gap : { missingCountries: ["BR"] }}
          uploadHref="/admin/policy?view=files&upload=1"
        />,
      );
      await user.click(screen.getByRole("button", { name: "Publish" }));
      const dialog = await screen.findByRole("dialog", { name: "Publish this policy?" });
      await within(dialog).findByRole("radiogroup", { name: "No HR contact for sensitive cases" });
      return { user, dialog };
    }

    it("needs a fix before publishing and keeps the previous contact in one step", async () => {
      const { user, dialog } = await openDialog();
      const confirm = within(dialog).getByRole("button", { name: "Publish" });
      expect(confirm).toBeDisabled();
      expect(within(dialog).getByRole("status")).toHaveTextContent("Choose a fix to publish.");
      expect(within(dialog).getByText("“Email people-care@varanda.example.”")).toBeInTheDocument();
      expect(within(dialog).getByText("Recommended")).toBeInTheDocument();

      await user.click(within(dialog).getByRole("radio", { name: /Keep previous version/ }));
      expect(within(dialog).getByRole("status")).toHaveTextContent("Publish applies this fix and publishes the policy.");
      await user.click(confirm);
      expect(publishDraft).toHaveBeenLastCalledWith({ BR: null }, { type: "KEEP_PREVIOUS" });
    });

    it("sets the contact here once the field is filled", async () => {
      const { user, dialog } = await openDialog(false);
      expect(within(dialog).queryByRole("radio", { name: /Keep previous version/ })).not.toBeInTheDocument();

      await user.click(within(dialog).getByRole("radio", { name: /Set it here/ }));
      expect(within(dialog).getByRole("status")).toHaveTextContent("Add a link, email or channel to publish.");
      expect(within(dialog).getByRole("button", { name: "Publish" })).toBeDisabled();

      await user.type(within(dialog).getByRole("textbox", { name: "Link, email or channel" }), "#hr-care");
      await user.click(within(dialog).getByRole("button", { name: "Publish" }));
      expect(publishDraft).toHaveBeenLastCalledWith({ BR: null }, { type: "SET_HERE", contact: "#hr-care" });
    });

    it("uploads a file from the Add files drawer instead of publishing", async () => {
      const { user, dialog } = await openDialog();
      await user.click(within(dialog).getByRole("radio", { name: /Upload a file/ }));
      expect(within(dialog).getByRole("button", { name: "Publish" })).toBeDisabled();
      expect(within(dialog).getByRole("link", { name: "Choose file" })).toHaveAttribute("href", "/admin/policy?view=files&upload=1");
    });
  });
});
