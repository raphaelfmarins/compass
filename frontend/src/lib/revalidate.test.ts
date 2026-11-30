import { revalidatePath } from "next/cache";
import { revalidateScreens } from "./revalidate";

vi.mock("next/cache", () => ({ revalidatePath: vi.fn() }));

describe("revalidateScreens", () => {
  it("revalidates every screen, so the browser drops prefetched screens too", () => {
    revalidateScreens();

    expect(revalidatePath).toHaveBeenCalledWith("/", "layout");
  });
});
