import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { createTranslator } from "next-intl";
import { describe, expect, it, vi } from "vitest";
import messages from "../../../messages/en-US.json";
import type { Rule } from "@/lib/api/types";
import { renderWithIntl } from "@/test/render";
import { ChangeList } from "./change-list";

vi.mock("next-intl/server", () => ({
  getLocale: async () => "en-US",
  getTranslations: async (namespace: string) => createTranslator({ locale: "en-US", messages, namespace: namespace as "policy" }),
}));

function rule(id: string, text: string, translation?: Rule["translation"]): Rule {
  return { id, topic: "TIME_OFF", text, origin: "FILE", appliesTo: { countries: ["BR"] }, translation };
}

describe("ChangeList", () => {
  it("shows both sides of a change in the Admin's language, each with its original on demand", async () => {
    const user = userEvent.setup();
    const before = rule("r1", "Férias com 30 dias de aviso.", { from: "pt", text: "Vacation with 30 days' notice." });
    const after = rule("r2", "Férias com 45 dias de aviso.", { from: "pt", text: "Vacation with 45 days' notice." });
    renderWithIntl(await ChangeList({ items: [{ type: "CHANGED", topic: "TIME_OFF", before, after }] }));

    expect(screen.getByText("Vacation with 30 days' notice.")).toBeInTheDocument();
    expect(screen.getByText("Vacation with 45 days' notice.")).toBeInTheDocument();
    expect(screen.queryByText("Férias com 45 dias de aviso.")).not.toBeInTheDocument();

    const originals = screen.getAllByRole("button", { name: /original/i });
    expect(originals).toHaveLength(2);
    await user.click(originals[1]);
    expect(screen.getByText("Férias com 45 dias de aviso.")).toBeInTheDocument();
  });

  it("shows a rule without a translation in its original text only", async () => {
    renderWithIntl(await ChangeList({ items: [{ type: "ADDED", topic: "TIME_OFF", after: rule("r3", "Remote work 2 days a week.") }] }));

    expect(screen.getByText("Remote work 2 days a week.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /original/i })).not.toBeInTheDocument();
  });
});
