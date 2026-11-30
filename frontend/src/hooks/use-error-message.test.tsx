import { renderHook } from "@testing-library/react";
import { NextIntlClientProvider } from "next-intl";
import { describe, expect, it } from "vitest";
import enUS from "../../messages/en-US.json";
import frFR from "../../messages/fr-FR.json";
import { useErrorMessage } from "./use-error-message";

function messageIn(locale: string, messages: typeof enUS) {
  const { result } = renderHook(() => useErrorMessage(), {
    wrapper: ({ children }) => (
      <NextIntlClientProvider locale={locale} timeZone="UTC" messages={messages}>
        {children}
      </NextIntlClientProvider>
    ),
  });
  return result.current;
}

describe("useErrorMessage", () => {
  it("says what a known code means, in the viewer's language", () => {
    expect(messageIn("en-US", enUS)("ROLLOUT_IN_PROGRESS")).toBe("A rollout is in progress. Try again once it finishes.");
    expect(messageIn("fr-FR", frFR)("SITUATION_DONE")).toBe("Cette situation est déjà terminée.");
  });

  it("falls back to the generic message for any other code", () => {
    expect(messageIn("en-US", enUS)("INTERNAL_SERVER_ERROR")).toBe("Something went wrong. Try again.");
    expect(messageIn("en-US", enUS)("UNEXPECTED")).toBe("Something went wrong. Try again.");
  });
});
