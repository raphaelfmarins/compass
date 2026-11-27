export type ActionResult = { error?: string };

/** Runs a mutation and turns a failure into a message the UI can show, keeping redirects (sign-in) intact. */
export async function toActionResult(run: () => Promise<unknown>): Promise<ActionResult> {
  try {
    await run();
    return {};
  } catch (error) {
    if (isNextControlFlow(error)) throw error;
    return { error: error instanceof Error ? error.message : String(error) };
  }
}

function isNextControlFlow(error: unknown): boolean {
  const digest = (error as { digest?: unknown } | null)?.digest;
  return typeof digest === "string" && (digest.startsWith("NEXT_REDIRECT") || digest.startsWith("NEXT_HTTP_ERROR"));
}
