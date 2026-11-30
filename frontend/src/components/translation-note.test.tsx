import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { renderWithIntl } from "@/test/render";
import { TranslationNote } from "./translation-note";

describe("TranslationNote", () => {
  it("names the source language and reveals the original on demand", async () => {
    const user = userEvent.setup();
    const original = "As férias podem ser fracionadas; um dos períodos deve ter no mínimo 14 dias corridos.";
    renderWithIntl(<TranslationNote from="pt" original={original} />);

    expect(screen.getByText("Translated from Portuguese")).toBeInTheDocument();
    expect(screen.queryByText(original)).not.toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Show original" }));
    expect(screen.getByText(original)).toHaveAttribute("lang", "pt");
    expect(screen.getByRole("button", { name: "Hide original" })).toHaveAttribute("aria-expanded", "true");

    await user.click(screen.getByRole("button", { name: "Hide original" }));
    expect(screen.queryByText(original)).not.toBeInTheDocument();
  });
});
