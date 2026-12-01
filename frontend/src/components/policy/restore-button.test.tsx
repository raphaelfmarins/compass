import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { restoreVersion } from "@/app/[locale]/admin/policy/actions";
import { renderWithIntl } from "@/test/render";
import { RestoreButton } from "./restore-button";

const push = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ push }) }));
vi.mock("@/app/[locale]/admin/policy/actions", () => ({
  restoreVersion: vi.fn(async () => ({ draftId: "v-draft" })),
}));

const props = { versionId: "v-1", rolloutPending: false, publishing: false };

describe("RestoreButton", () => {
  beforeEach(() => {
    push.mockClear();
    vi.mocked(restoreVersion).mockClear();
  });

  it("without a draft, restores at once and opens the new draft's changes", async () => {
    const user = userEvent.setup();
    renderWithIntl(<RestoreButton {...props} />);

    await user.click(screen.getByRole("button", { name: "Restore" }));

    expect(restoreVersion).toHaveBeenCalledWith("v-1", undefined);
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(push).toHaveBeenCalledWith("/admin/policy?v=v-draft&view=changes");
  });

  it("with a draft, asks before replacing that draft", async () => {
    const user = userEvent.setup();
    renderWithIntl(<RestoreButton {...props} draftId="v-old-draft" />);

    await user.click(screen.getByRole("button", { name: "Restore" }));
    const dialog = await screen.findByRole("dialog", { name: "Replace the draft?" });
    expect(restoreVersion).not.toHaveBeenCalled();

    await user.click(within(dialog).getByRole("button", { name: "Replace draft" }));
    expect(restoreVersion).toHaveBeenCalledWith("v-1", "v-old-draft");
  });

  it("keeps the draft when the replacement is cancelled", async () => {
    const user = userEvent.setup();
    renderWithIntl(<RestoreButton {...props} draftId="v-old-draft" />);

    await user.click(screen.getByRole("button", { name: "Restore" }));
    await user.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Cancel" }));

    expect(restoreVersion).not.toHaveBeenCalled();
  });

  it("shows the error and stays when restoring fails", async () => {
    vi.mocked(restoreVersion).mockResolvedValueOnce({ error: "UNEXPECTED" });
    const user = userEvent.setup();
    renderWithIntl(<RestoreButton {...props} />);

    await user.click(screen.getByRole("button", { name: "Restore" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Something went wrong. Try again.");
    expect(push).not.toHaveBeenCalled();
  });

  it("waits for a pending rollout or a publish to finish", () => {
    const { unmount } = renderWithIntl(<RestoreButton {...props} rolloutPending />);
    expect(screen.getByRole("button", { name: "Restore" })).toBeDisabled();
    unmount();

    renderWithIntl(<RestoreButton {...props} publishing />);
    expect(screen.getByRole("button", { name: "Restore" })).toBeDisabled();
  });
});
