import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { removeFile } from "@/app/admin/policy/actions";
import { file } from "@/test/fixtures";
import { renderWithIntl } from "@/test/render";
import { FileTable } from "./file-table";

vi.mock("@/app/admin/policy/actions", () => ({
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
});
