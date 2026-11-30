import { savePreferences, setLanguage } from "@/app/[locale]/(manager)/actions";
import { getMe } from "@/lib/api/manager";
import { getRoles } from "@/lib/api/client";
import { saveAdminLanguage } from "./actions";

vi.mock("next/navigation", () => ({
  redirect: vi.fn((path: string) => {
    throw new Error(`redirect ${path}`);
  }),
}));
vi.mock("@/lib/api/client", () => ({ getRoles: vi.fn() }));
vi.mock("@/lib/api/manager", () => ({ getMe: vi.fn() }));
vi.mock("@/app/[locale]/(manager)/actions", () => ({ savePreferences: vi.fn(async () => ({})), setLanguage: vi.fn() }));

const LOCATION = "BR-SP-sao-paulo";

describe("saveAdminLanguage", () => {
  beforeEach(() => vi.clearAllMocks());

  it("sets the language cookie and returns to Policy", async () => {
    vi.mocked(getRoles).mockResolvedValue(["ADMIN"]);

    await expect(saveAdminLanguage("fr-FR")).rejects.toThrow("redirect /admin/policy");

    expect(setLanguage).toHaveBeenCalledWith("fr-FR");
    expect(getMe).not.toHaveBeenCalled();
    expect(savePreferences).not.toHaveBeenCalled();
  });

  it("also saves the language on the manager profile of an admin who is a manager", async () => {
    vi.mocked(getRoles).mockResolvedValue(["ADMIN", "MANAGER"]);
    vi.mocked(getMe).mockResolvedValue({ name: "Helena", email: "h@x", status: "ACTIVE", onboarded: true, language: "en-US", location: LOCATION });

    await expect(saveAdminLanguage("pt-BR")).rejects.toThrow("redirect /admin/policy");

    expect(savePreferences).toHaveBeenCalledWith({ language: "pt-BR", location: LOCATION });
  });

  it("leaves a manager profile without location to Welcome", async () => {
    vi.mocked(getRoles).mockResolvedValue(["ADMIN", "MANAGER"]);
    vi.mocked(getMe).mockResolvedValue({ name: "Helena", email: "h@x", status: "INVITED", onboarded: false });

    await expect(saveAdminLanguage("pt-BR")).rejects.toThrow("redirect /admin/policy");

    expect(savePreferences).not.toHaveBeenCalled();
    expect(setLanguage).toHaveBeenCalledWith("pt-BR");
  });

  it("stays on the page when the profile update fails", async () => {
    vi.mocked(getRoles).mockResolvedValue(["ADMIN", "MANAGER"]);
    vi.mocked(getMe).mockResolvedValue({ name: "Helena", email: "h@x", status: "ACTIVE", onboarded: true, location: LOCATION });
    vi.mocked(savePreferences).mockResolvedValueOnce({ error: "500" });

    expect(await saveAdminLanguage("pt-BR")).toEqual({ error: "500" });
  });
});
