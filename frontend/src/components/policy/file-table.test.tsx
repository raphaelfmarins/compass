import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { listFileRules, removeFile, replaceFile } from "@/app/[locale]/admin/policy/actions";
import { file } from "@/test/fixtures";
import { renderWithIntl } from "@/test/render";
import { FileTable } from "./file-table";

vi.mock("@/app/[locale]/admin/policy/actions", () => ({
  removeFile: vi.fn(async () => ({})),
  replaceFile: vi.fn(async () => ({})),
  listFileRules: vi.fn(async () => []),
}));

describe("FileTable", () => {
  const files = [file(), file({ id: "f-2", name: "17-us-pto.txt" })];

  async function remove(name: string) {
    const user = userEvent.setup();
    const row = screen.getByText(name).closest<HTMLElement>('[role="row"]')!;
    await user.click(within(row).getByRole("button", { name: "Edit file" }));
    await user.click(await screen.findByRole("menuitem", { name: "Remove" }));
  }

  it("flags a processed file without rules and says what to check instead of loading rules", async () => {
    const user = userEvent.setup();
    renderWithIntl(<FileTable files={[file({ id: "f-9", name: "menu.pdf", ruleCount: 0 })]} versionId="v-draft" editable country="BR" />);

    const row = screen.getByText("menu.pdf").closest<HTMLElement>('[role="row"]')!;
    expect(within(row).getByText("0")).toHaveClass("font-bold", "text-draft-foreground");
    expect(within(row).getByRole("progressbar", { name: "Ready" })).toHaveAttribute("aria-valuenow", "100");

    await user.click(within(row).getByRole("button", { name: "Show rules from menu.pdf" }));
    expect(screen.getByRole("status")).toHaveTextContent("No policy rules found. Check that this is a policy file, or remove it.");
    expect(screen.queryByText("Rules extracted from this file appear here.")).not.toBeInTheDocument();
    expect(listFileRules).not.toHaveBeenCalledWith("v-draft", "f-9", expect.anything(), "en-US");
  });

  it("keeps Download but disables Replace and Remove until publishing finishes", async () => {
    const user = userEvent.setup();
    renderWithIntl(<FileTable files={files} versionId="v-draft" editable publishing />);

    const row = screen.getByText("17-us-pto.txt").closest<HTMLElement>('[role="row"]')!;
    await user.click(within(row).getByRole("button", { name: "Edit file" }));
    expect(await screen.findByRole("menuitem", { name: "Download" })).not.toHaveAttribute("aria-disabled");
    const remove = screen.getByRole("menuitem", { name: "Remove" });
    expect(remove).toHaveAttribute("aria-disabled", "true");
    expect(screen.getByRole("menuitem", { name: "Replace" })).toHaveAttribute("aria-disabled", "true");
    expect(remove.parentElement).toHaveAttribute("title", "Available after publishing");

    await user.click(remove);
    expect(removeFile).not.toHaveBeenCalled();
  });

  it("hides a removed file at once", async () => {
    let succeed!: () => void;
    vi.mocked(removeFile).mockImplementationOnce(() => new Promise((resolve) => (succeed = () => resolve({}))));
    renderWithIntl(<FileTable files={files} versionId="v-draft" editable />);

    await remove("17-us-pto.txt");
    expect(removeFile).toHaveBeenCalledWith("f-2");
    expect(screen.queryByText("17-us-pto.txt")).not.toBeInTheDocument();
    expect(screen.getByText("03-brasil-ferias-v4.docx")).toBeInTheDocument();
    succeed();
  });

  it("brings the file back with an error when removal fails", async () => {
    let fail!: () => void;
    vi.mocked(removeFile).mockImplementationOnce(() => new Promise((resolve) => (fail = () => resolve({ error: "404" }))));
    renderWithIntl(<FileTable files={files} versionId="v-draft" editable />);

    await remove("17-us-pto.txt");
    expect(screen.queryByText("17-us-pto.txt")).not.toBeInTheDocument();

    fail();
    expect(await screen.findByRole("alert")).toHaveTextContent("Something went wrong. Try again.");
    expect(await screen.findByText("17-us-pto.txt")).toBeInTheDocument();
  });

  it("shows a blocked file in red with its finding instead of rules", async () => {
    const user = userEvent.setup();
    const blocked = file({ id: "f-3", name: "08-france-travail-dimanche.docx", status: "BLOCKED", progress: 40, ruleCount: undefined, blockReason: "HIDDEN_INSTRUCTIONS", blockPage: 3 });
    renderWithIntl(<FileTable files={[blocked]} versionId="v-draft" editable country="FR" />);

    const row = screen.getByText("08-france-travail-dimanche.docx").closest<HTMLElement>('[role="row"]')!;
    expect(within(row).getByText("Blocked")).toBeInTheDocument();
    expect(within(row).getByRole("progressbar", { name: "Blocked" })).toBeInTheDocument();
    expect(within(row).getByText("—")).toBeInTheDocument();

    await user.click(within(row).getByRole("button", { name: "Show rules from 08-france-travail-dimanche.docx" }));
    expect(screen.getByText("Page 3 has instructions aimed at an AI. For safety, this file can't be used.")).toBeInTheDocument();
    expect(listFileRules).not.toHaveBeenCalledWith("v-draft", "f-3", expect.anything(), "en-US");

    await user.click(within(row).getByRole("button", { name: "Edit file" }));
    expect(await screen.findByRole("menuitem", { name: "Download" })).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: "Replace" })).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: "Remove" })).toBeInTheDocument();
  });

  it("lists a global file's rules once, as applying to all countries", async () => {
    const user = userEvent.setup();
    vi.mocked(listFileRules).mockResolvedValueOnce([
      { id: "r1", topic: "TIME_OFF", text: "Approve within 3 days.", origin: "FILE", appliesTo: { countries: ["BR", "FR", "US"] } },
    ]);
    renderWithIntl(<FileTable files={[file({ id: "f-g", name: "02-global-time-off.txt", countries: ["BR", "FR", "US"] })]} versionId="v-draft" editable />);

    await user.click(screen.getByRole("button", { name: "Show rules from 02-global-time-off.txt" }));

    expect(await screen.findByText("Applies to · All countries")).toBeInTheDocument();
    expect(listFileRules).toHaveBeenCalledWith("v-draft", "f-g", undefined, "en-US");
  });

  it("shows a file's rules in the Admin's language, with the original on demand", async () => {
    const user = userEvent.setup();
    vi.mocked(listFileRules).mockResolvedValueOnce([
      {
        id: "r1",
        topic: "TIME_OFF",
        text: "Aprovar em até 3 dias.",
        origin: "FILE",
        appliesTo: { countries: ["BR"] },
        translation: { text: "Approve within 3 days.", from: "pt" },
      },
    ]);
    renderWithIntl(<FileTable files={[file({ id: "f-t" })]} versionId="v-draft" editable country="BR" />);

    await user.click(screen.getByRole("button", { name: "Show rules from 03-brasil-ferias-v4.docx" }));

    expect(await screen.findByText("Approve within 3 days.")).toBeInTheDocument();
    expect(screen.queryByText("Aprovar em até 3 dias.")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: /original/i })).toBeInTheDocument();
  });

  it("says how many links won't be shown to managers", async () => {
    const user = userEvent.setup();
    renderWithIntl(<FileTable files={[file({ hiddenLinkCount: 1 })]} versionId="v-draft" editable country="BR" />);

    await user.click(screen.getByRole("button", { name: "Show rules from 03-brasil-ferias-v4.docx" }));
    expect(await screen.findByText("1 link won't be shown to managers")).toBeInTheDocument();
  });

  it("explains why a replacement was not accepted", async () => {
    vi.mocked(replaceFile).mockResolvedValueOnce({ rejected: "MACROS" });
    const user = userEvent.setup();
    const { container } = renderWithIntl(<FileTable files={[file()]} versionId="v-draft" editable country="BR" />);

    await user.upload(container.querySelector<HTMLInputElement>('input[type="file"]')!, new File(["x"], "benefits.docx"));
    expect(await screen.findByRole("alert")).toHaveTextContent("Not accepted: contains macros");
  });
});
