import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { publishDraft, uploadFiles } from "@/app/[locale]/admin/policy/actions";
import type { PolicyFile } from "@/lib/api/types";
import { file } from "@/test/fixtures";
import { renderWithIntl } from "@/test/render";
import { PublishMenu } from "./publish-menu";

vi.mock("@/app/[locale]/admin/policy/actions", () => ({
  publishDraft: vi.fn(async () => ({})),
  discardDraft: vi.fn(async () => ({})),
  uploadFiles: vi.fn(async () => ({ accepted: ["f-new"], rejected: [] })),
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

  it("stays disabled as Publishing… while the draft is being published", () => {
    renderWithIntl(<PublishMenu countries={["BR"]} canPublish publishing />);
    const publish = screen.getByRole("button", { name: "Publishing…" });
    expect(publish).toBeDisabled();
    expect(publish).toHaveAttribute("title", "Publishing…");
  });

  it("disables Discard until publishing finishes", async () => {
    const user = userEvent.setup();
    renderWithIntl(<PublishMenu countries={["BR"]} canPublish publishing />);

    const more = screen.getByRole("button", { name: "More publish options" });
    expect(more).toBeDisabled();
    await user.hover(more.parentElement!);
    expect(await screen.findByRole("tooltip")).toHaveTextContent("Available after publishing");
  });

  it("explains a publish already running", async () => {
    vi.mocked(publishDraft).mockResolvedValueOnce({ error: "PUBLISH_IN_PROGRESS" });
    const user = userEvent.setup();
    renderWithIntl(<PublishMenu countries={["BR"]} canPublish />);

    await user.click(screen.getByRole("button", { name: "Publish" }));
    await user.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Publish policy" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("This policy is already being published. It goes live when it finishes.");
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
    const draftFiles = [file()];

    async function openDialog(withPrevious = true) {
      const user = userEvent.setup();
      const view = renderWithIntl(
        <PublishMenu countries={["BR"]} canPublish gap={withPrevious ? gap : { missingCountries: ["BR"] }} files={draftFiles} />,
      );
      await user.click(screen.getByRole("button", { name: "Publish" }));
      const dialog = await screen.findByRole("dialog", { name: "Publish this policy?" });
      await within(dialog).findByRole("radiogroup", { name: "No HR contact for sensitive cases" });
      return { user, dialog, rerender: view.rerender };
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

    describe("uploading a file in the dialog", () => {
      const pdf = new File(["%PDF-1.7"], "15-global-hr-support.pdf", { type: "application/pdf" });

      async function uploadInDialog() {
        const opened = await openDialog();
        await opened.user.upload(within(opened.dialog).getByTestId("gap-upload-input"), pdf);
        return opened;
      }

      const menu = (files: PolicyFile[], withGap: boolean) => (
        <PublishMenu countries={["BR"]} canPublish={false} gap={withGap ? gap : undefined} files={files} />
      );

      it("uploads the chosen file and shows its progress while it is processed", async () => {
        const { dialog, rerender } = await uploadInDialog();

        const form = vi.mocked(uploadFiles).mock.lastCall![0];
        expect((form.get("files") as File).name).toBe("15-global-hr-support.pdf");
        expect(within(dialog).getByRole("radio", { name: /Upload a file/ })).toBeChecked();

        rerender(menu([...draftFiles, file({ id: "f-new", status: "PROCESSING", progress: 40 })], false));
        expect(await within(dialog).findByText("Processing… 40%")).toBeInTheDocument();
        expect(within(dialog).getByRole("status")).toHaveTextContent("Publish becomes available once the file is processed.");
        expect(within(dialog).getByRole("button", { name: "Publish" })).toBeDisabled();
      });

      it("publishes without a fix once the file covers the HR contact", async () => {
        const { user, dialog, rerender } = await uploadInDialog();

        rerender(menu([...draftFiles, file({ id: "f-new" })], false));
        expect(await within(dialog).findByText("Processed · covers how managers reach HR for sensitive cases.")).toBeInTheDocument();
        const confirm = within(dialog).getByRole("button", { name: "Publish" });
        expect(confirm).toBeEnabled();

        await user.click(confirm);
        expect(publishDraft).toHaveBeenLastCalledWith({ BR: null }, undefined);
      });

      it("says when the processed file doesn't cover the contact and keeps the other fixes", async () => {
        const { user, dialog, rerender } = await uploadInDialog();

        rerender(menu([...draftFiles, file({ id: "f-new" })], true));
        expect(
          await within(dialog).findByText("This file doesn't say how managers reach HR for sensitive cases."),
        ).toBeInTheDocument();
        expect(within(dialog).getByRole("status")).toHaveTextContent("Choose another fix to publish.");
        expect(within(dialog).getByRole("button", { name: "Publish" })).toBeDisabled();

        await user.click(within(dialog).getByRole("radio", { name: /Keep previous version/ }));
        await user.click(within(dialog).getByRole("button", { name: "Publish" }));
        expect(publishDraft).toHaveBeenLastCalledWith({ BR: null }, { type: "KEEP_PREVIOUS" });
      });

      it("shows the finding of a blocked file", async () => {
        const { dialog, rerender } = await uploadInDialog();

        rerender(menu([...draftFiles, file({ id: "f-new", status: "BLOCKED", blockReason: "HIDDEN_INSTRUCTIONS", blockPage: 2 })], true));
        expect(await within(dialog).findByText("Page 2 has instructions aimed at an AI. For safety, this file can't be used.")).toBeInTheDocument();
        expect(within(dialog).getByRole("radio", { name: /Set it here/ })).toBeEnabled();
      });

      it("shows why a file was not accepted", async () => {
        vi.mocked(uploadFiles).mockResolvedValueOnce({ accepted: [], rejected: [{ name: "15-global-hr-support.pdf", reason: "PASSWORD_PROTECTED" }] });
        const { dialog } = await uploadInDialog();

        expect(await within(dialog).findByText("Not accepted: password protected")).toBeInTheDocument();
        expect(within(dialog).getByRole("button", { name: "Publish" })).toBeDisabled();
      });
    });
  });
});
