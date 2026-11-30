import { renderHook } from "@testing-library/react";
import { NextIntlClientProvider } from "next-intl";
import { describe, expect, it } from "vitest";
import enUS from "../../messages/en-US.json";
import ptBR from "../../messages/pt-BR.json";
import { useFileIssue } from "./use-file-issue";
import { file } from "@/test/fixtures";

function issueIn(locale: string, messages: typeof enUS) {
  const { result } = renderHook(() => useFileIssue(), {
    wrapper: ({ children }) => (
      <NextIntlClientProvider locale={locale} timeZone="UTC" messages={messages}>
        {children}
      </NextIntlClientProvider>
    ),
  });
  return result.current;
}

describe("useFileIssue", () => {
  const issue = issueIn("en-US", enUS);

  it("names the page with hidden instructions when known", () => {
    expect(issue(file({ status: "BLOCKED", blockReason: "HIDDEN_INSTRUCTIONS", blockPage: 3 }))).toBe(
      "Page 3 has instructions aimed at an AI. For safety, this file can't be used.",
    );
    expect(issue(file({ status: "BLOCKED", blockReason: "HIDDEN_INSTRUCTIONS" }))).toBe(
      "This file has instructions aimed at an AI. For safety, it can't be used.",
    );
  });

  it("says malware was deleted", () => {
    expect(issue(file({ status: "BLOCKED", blockReason: "MALWARE" }))).toBe("We found malware in this file and deleted it.");
  });

  it("explains each failure reason, with a generic line when the reason is missing", () => {
    expect(issue(file({ status: "FAILED", failureReason: "NO_TEXT" }))).toBe(
      "This file has no text we can read, like a scanned image. Replace it with a text version.",
    );
    expect(issue(file({ status: "FAILED" }))).toBe("Can't read this file");
  });

  it("has nothing to say about a usable file", () => {
    expect(issue(file({ status: "PROCESSED" }))).toBeUndefined();
  });

  it("speaks the viewer's language", () => {
    expect(issueIn("pt-BR", ptBR)(file({ status: "BLOCKED", blockReason: "HIDDEN_INSTRUCTIONS", blockPage: 3 }))).toBe(
      "A página 3 tem instruções direcionadas a uma IA. Por segurança, este arquivo não pode ser usado.",
    );
  });
});
