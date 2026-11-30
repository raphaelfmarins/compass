import "server-only";
import { revalidatePath } from "next/cache";

/**
 * Called from Server Actions after a mutation. The BFF caches no data, so this only makes the action re-render the
 * current screen and makes the browser drop its prefetched screens: none shows data from before the mutation.
 */
export function revalidateScreens() {
  revalidatePath("/", "layout");
}
