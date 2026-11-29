import { fireEvent, screen, waitFor } from "@testing-library/react";
import { uploadFiles } from "@/app/[locale]/admin/policy/actions";
import { renderWithIntl } from "@/test/render";
import { FirstAccess } from "./first-access";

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

const drop = (files: File[]) =>
  fireEvent.drop(screen.getByRole("region", { name: "Add your policy files" }), { dataTransfer: { files } });

describe("FirstAccess", () => {
  beforeEach(() => {
    navigation.params = new URLSearchParams();
    navigation.replace.mockClear();
    vi.mocked(uploadFiles).mockClear();
  });

  it("invites the admin to add the first policy files", () => {
    renderWithIntl(<FirstAccess blocked={false} />);

    expect(screen.getByRole("heading", { name: "Add your policy files" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Add files" })).toBeEnabled();
    expect(screen.getByText("PDF, DOCX or TXT")).toBeInTheDocument();
  });

  it("opens the Add files drawer when files are dropped", () => {
    renderWithIntl(<FirstAccess blocked={false} />);

    drop([new File(["a"], "a.pdf")]);
    expect(navigation.replace).toHaveBeenCalledWith("/admin/policy?upload=1", { scroll: false });
  });

  it("uploads the dropped files once the drawer is open", async () => {
    navigation.params = new URLSearchParams("upload=1");
    renderWithIntl(<FirstAccess blocked={false} />);

    drop([new File(["a"], "a.pdf"), new File(["b"], "b.docx")]);
    await waitFor(() => expect(uploadFiles).toHaveBeenCalledTimes(1));
    expect(vi.mocked(uploadFiles).mock.calls[0][0].getAll("files")).toHaveLength(2);
  });

  it("ignores drops while a rollout is pending", () => {
    renderWithIntl(<FirstAccess blocked />);

    drop([new File(["a"], "a.pdf")]);
    expect(navigation.replace).not.toHaveBeenCalled();
    expect(uploadFiles).not.toHaveBeenCalled();
  });
});
