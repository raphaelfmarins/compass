import { cookies } from "next/headers";
import { switchApp } from "./actions";

const set = vi.fn();

vi.mock("next/headers", () => ({ cookies: vi.fn(async () => ({ set })) }));
vi.mock("next/navigation", () => ({
  redirect: vi.fn((path: string) => {
    throw new Error(`redirect ${path}`);
  }),
}));

describe("switchApp", () => {
  beforeEach(() => vi.clearAllMocks());
  afterEach(() => vi.unstubAllEnvs());

  it("remembers Manager for the browser session and opens New situation", async () => {
    await expect(switchApp("manager")).rejects.toThrow("redirect /");

    expect(set).toHaveBeenCalledWith("compass_app", "manager", { path: "/", sameSite: "lax", secure: false, httpOnly: true });
  });

  it("remembers Admin and opens Policy, with a Secure cookie in production", async () => {
    vi.stubEnv("NODE_ENV", "production");

    await expect(switchApp("admin")).rejects.toThrow("redirect /admin/policy");

    expect(set).toHaveBeenCalledWith("compass_app", "admin", { path: "/", sameSite: "lax", secure: true, httpOnly: true });
  });

  it("rejects an unknown app without setting the cookie", async () => {
    await expect(switchApp("hr" as never)).rejects.toThrow("Unknown app");

    expect(cookies).not.toHaveBeenCalled();
  });
});
