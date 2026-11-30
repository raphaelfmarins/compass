import { ApiError } from "./api/client";

/** `error` is the API problem `code` (or UNEXPECTED); the UI turns it into copy with `useErrorMessage`. */
export type ActionResult = { error?: string };

/** Runs a mutation and turns a failure into an error code, keeping redirects (sign-in) intact. */
export async function toActionResult(run: () => Promise<unknown>): Promise<ActionResult> {
  try {
    await run();
    return {};
  } catch (error) {
    if (isNextControlFlow(error)) throw error;
    return { error: (error instanceof ApiError && error.problem?.code) || "UNEXPECTED" };
  }
}

function isNextControlFlow(error: unknown): boolean {
  const digest = (error as { digest?: unknown } | null)?.digest;
  return typeof digest === "string" && (digest.startsWith("NEXT_REDIRECT") || digest.startsWith("NEXT_HTTP_ERROR"));
}
