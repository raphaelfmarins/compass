import * as api from "@/lib/api/settings";
import { revalidateScreens } from "@/lib/revalidate";
import { disableManagerGroup, enableManagerGroups } from "./actions";

vi.mock("@/lib/revalidate", () => ({ revalidateScreens: vi.fn() }));
vi.mock("@/lib/api/settings", () => ({ enableManagerGroup: vi.fn(), disableManagerGroup: vi.fn() }));

describe("settings actions", () => {
  beforeEach(() => vi.clearAllMocks());

  it("re-renders with fresh data after a change", async () => {
    expect(await enableManagerGroups(["a@x", "b@x"])).toEqual({});

    expect(api.enableManagerGroup).toHaveBeenCalledTimes(2);
    expect(revalidateScreens).toHaveBeenCalledOnce();
  });

  it("also re-renders when the change fails, so the screen shows what the API holds", async () => {
    vi.mocked(api.disableManagerGroup).mockRejectedValueOnce(new Error("down"));

    expect(await disableManagerGroup("a@x")).toEqual({ error: "UNEXPECTED" });
    expect(revalidateScreens).toHaveBeenCalledOnce();
  });
});
