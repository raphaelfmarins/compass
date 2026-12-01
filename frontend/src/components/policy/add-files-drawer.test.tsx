import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { removeFile, uploadFiles } from "@/app/[locale]/admin/policy/actions";
import { file } from "@/test/fixtures";
import { renderWithIntl } from "@/test/render";
import { AddFilesButton } from "./add-files-drawer";

const navigation = vi.hoisted(() => ({ params: new URLSearchParams(), replace: vi.fn() }));

vi.mock("next/navigation", () => ({
  usePathname: () => "/admin/policy",
  useRouter: () => ({ replace: navigation.replace }),
  useSearchParams: () => navigation.params,
}));

vi.mock("@/app/[locale]/admin/policy/actions", () => ({
  uploadFiles: vi.fn(async () => ({ accepted: [], rejected: [] })),
  removeFile: vi.fn(async () => ({})),
}));

describe("AddFilesButton", () => {
  beforeEach(() => {
    navigation.params = new URLSearchParams();
    navigation.replace.mockClear();
  });

  it("is disabled with an explanation while a rollout is pending", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AddFilesButton files={[]} blocked />);

    const button = screen.getByRole("button", { name: "Add files" });
    expect(button).toBeDisabled();
    await user.hover(button.parentElement!);
    expect(await screen.findByRole("tooltip")).toHaveTextContent("A new draft can start after the rollout finishes");
  });

  it("is disabled until publishing finishes", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AddFilesButton files={[]} blocked={false} publishing />);

    const button = screen.getByRole("button", { name: "Add files" });
    expect(button).toBeDisabled();
    await user.hover(button.parentElement!);
    expect(await screen.findByRole("tooltip")).toHaveTextContent("Available after publishing");
  });

  it("opens the drawer through the URL", async () => {
    const user = userEvent.setup();
    renderWithIntl(<AddFilesButton files={[]} blocked={false} />);

    await user.click(screen.getByRole("button", { name: "Add files" }));
    expect(navigation.replace).toHaveBeenCalledWith("/admin/policy?upload=1", { scroll: false });
  });

  it("leaves the selected version when it opens, so the page lands on the draft the upload creates", async () => {
    navigation.params = new URLSearchParams("v=live-id&view=files");
    const user = userEvent.setup();
    renderWithIntl(<AddFilesButton files={[]} blocked={false} />);

    await user.click(screen.getByRole("button", { name: "Add files" }));
    expect(navigation.replace).toHaveBeenCalledWith("/admin/policy?view=files&upload=1", { scroll: false });
  });

  it("uploads every chosen file and shows draft progress", async () => {
    navigation.params = new URLSearchParams("upload=1");
    const user = userEvent.setup();
    renderWithIntl(<AddFilesButton files={[file(), file({ id: "f-2", name: "17-us-pto.txt", status: "PROCESSING", progress: 40 })]} blocked={false} />);

    expect(await screen.findByText("Processing · 1 of 2 ready")).toBeInTheDocument();
    expect(screen.getByText("Goes to a draft · managers keep the live policy until you publish.")).toBeInTheDocument();

    const chosen = [new File(["a"], "a.pdf"), new File(["b"], "b.docx")];
    await user.upload(screen.getByTestId("upload-input"), chosen);
    const form = vi.mocked(uploadFiles).mock.calls[0][0];
    expect(form.getAll("files")).toHaveLength(2);
  });

  it("hides a removed file at once and brings it back when removal fails", async () => {
    navigation.params = new URLSearchParams("upload=1");
    let fail!: () => void;
    vi.mocked(removeFile).mockImplementationOnce(() => new Promise((resolve) => (fail = () => resolve({ error: "409" }))));
    const user = userEvent.setup();
    renderWithIntl(<AddFilesButton files={[file()]} blocked={false} />);

    await user.click(await screen.findByRole("button", { name: "Remove 03-brasil-ferias-v4.docx from draft" }));
    expect(screen.queryByText("03-brasil-ferias-v4.docx")).not.toBeInTheDocument();

    fail();
    expect(await screen.findByRole("alert")).toHaveTextContent("Something went wrong. Try again.");
    expect(await screen.findByText("03-brasil-ferias-v4.docx")).toBeInTheDocument();
  });

  it("shows rejected files with their reason and counts only accepted files", async () => {
    navigation.params = new URLSearchParams("upload=1");
    vi.mocked(uploadFiles).mockResolvedValueOnce({
      accepted: [],
      rejected: [
        { name: "benefits-2026.docm", reason: "MACROS" },
        { name: "handbook.pdf", reason: "PASSWORD_PROTECTED" },
      ],
    });
    const user = userEvent.setup();
    renderWithIntl(<AddFilesButton files={[file(), file({ id: "f-2", name: "17-us-pto.txt" })]} blocked={false} />);
    expect(await screen.findByRole("button", { name: "Done" })).toBeInTheDocument();

    await user.upload(screen.getByTestId("upload-input"), [new File(["a"], "benefits-2026.docm"), new File(["b"], "handbook.pdf")]);
    expect(await screen.findByText("Not accepted: contains macros")).toBeInTheDocument();
    expect(screen.getByText("Not accepted: password protected")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Add 2 files" })).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Remove benefits-2026.docm from draft" }));
    expect(screen.queryByText("benefits-2026.docm")).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Remove handbook.pdf from draft" }));
    expect(screen.getByRole("button", { name: "Done" })).toBeInTheDocument();
  });
});
