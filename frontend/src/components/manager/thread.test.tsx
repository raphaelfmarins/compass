import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { NextIntlClientProvider } from "next-intl";
import ptBR from "../../../messages/pt-BR.json";
import { rateMessage, reportMessage } from "@/app/[locale]/(manager)/actions";
import type { AssistantMessage } from "@/lib/api/types";
import { answer, clarify } from "@/test/manager-fixtures";
import { renderWithIntl } from "@/test/render";
import { AssistantReply, Progress } from "./thread";

vi.mock("@/app/[locale]/(manager)/actions", () => ({
  rateMessage: vi.fn(async () => ({})),
  reportMessage: vi.fn(async () => ({})),
}));

const sourceHref = (source: { fileId?: string }) => (source.fileId ? { href: `/sources/${source.fileId}` } : undefined);

describe("Progress", () => {
  it("shows one line with the current step, replaced as the step changes, and no motion when reduced", () => {
    const { rerender } = renderWithIntl(<Progress />);
    const status = screen.getByRole("status");
    expect(status).toHaveTextContent("Reading the situation");
    rerender(<Progress step="RETRIEVAL" />);
    expect(status).toHaveTextContent("Checking your company policy");
    expect(status).not.toHaveTextContent("Reading the situation");
    expect(screen.getByText("Checking your company policy")).toHaveClass("motion-reduce:animate-none");
  });
});

describe("AssistantReply", () => {
  it("renders the structured answer: verdict, why with sources, next steps with contacts, wellbeing and the HR message", () => {
    renderWithIntl(<AssistantReply message={answer} sourceHref={sourceHref} actions={{ situationId: "s1" }} />);

    expect(screen.getByText(answer.verdict!).tagName).toBe("STRONG");
    expect(screen.getByText("Why:").closest("p")).toHaveTextContent("Why: it involves health information, so HR decides.");
    expect(screen.getByRole("link", { name: "Temporary Staff, Brazil · §4" })).toHaveAttribute("href", "/sources/f1");
    expect(screen.queryByRole("link", { name: "Set by an admin" })).not.toBeInTheDocument();
    expect(screen.getByText("Next steps")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "people.br@varanda.example" })).toHaveAttribute("href", "mailto:people.br@varanda.example");
    expect(screen.getByRole("link", { name: "chat.example/people-br" })).toHaveAttribute("target", "_blank");
    expect(screen.getByText("people-br")).toBeInTheDocument();
    expect(screen.getByText(answer.wellbeing!)).toBeInTheDocument();
    expect(screen.getByText("Message to HR")).toBeInTheDocument();
  });

  it("marks each text Compass translated and reveals its original on demand", async () => {
    const user = userEvent.setup();
    const original = "Peça o atestado médico à colaboradora.";
    const translated: AssistantMessage = {
      ...answer,
      nextSteps: ["Ask what she needs at work now.", "Ask her for the medical certificate."],
      originals: [{ field: "NEXT_STEP", index: 1, from: "pt", text: original }],
    };
    renderWithIntl(<AssistantReply message={translated} sourceHref={sourceHref} actions={{ situationId: "s1" }} />);

    const step = screen.getByText("Ask her for the medical certificate.").closest("li")!;
    expect(within(step).getByText("Translated from Portuguese")).toBeInTheDocument();
    expect(screen.getAllByText(/Translated from/)).toHaveLength(1);
    expect(screen.queryByText(original)).not.toBeInTheDocument();

    await user.click(within(step).getByRole("button", { name: "Show original" }));
    expect(screen.getByText(original)).toHaveAttribute("lang", "pt");
  });

  it("shows the generic HR contact line as the first next step when the policy names no way to reach HR", () => {
    const generic: AssistantMessage = { ...answer, hrContact: { text: "Contact HR" } };
    renderWithIntl(<AssistantReply message={generic} sourceHref={sourceHref} actions={{ situationId: "s1" }} />);

    const steps = screen.getAllByRole("listitem");
    expect(steps[0]).toHaveTextContent(/^Contact HR\s*$/);
    expect(within(steps[0]).queryByRole("link")).not.toBeInTheDocument();
  });

  it.each([
    { field: "VERDICT", text: answer.verdict!, index: null },
    { field: "WHY", text: answer.why!, index: undefined },
    { field: "WELLBEING", text: answer.wellbeing!, index: undefined },
    { field: "HR_MESSAGE", text: answer.hrMessage!, index: undefined },
  ] as const)("marks a translated $field, its original next to it", async ({ field, text, index }) => {
    const user = userEvent.setup();
    const original = `Original ${field} em português.`;
    const translated: AssistantMessage = { ...answer, originals: [{ field, index: index as number | undefined, from: "pt", text: original }] };
    renderWithIntl(<AssistantReply message={translated} sourceHref={sourceHref} actions={{ situationId: "s1" }} />);

    expect(screen.getAllByText("Translated from Portuguese")).toHaveLength(1);
    expect(screen.getByText(text, { exact: false })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Show original" }));
    expect(screen.getByText(original)).toHaveAttribute("lang", "pt");
  });

  it("marks a translated clarifying question", () => {
    const translated: AssistantMessage = { ...clarify, originals: [{ field: "CLARIFY_QUESTION", from: "en", text: "Which contract is Marcos on?" }] };
    renderWithIntl(<AssistantReply message={translated} sourceHref={sourceHref} actions={{ situationId: "s1" }} />);

    expect(screen.getByText("Translated from English")).toBeInTheDocument();
  });

  it("renders an uncovered reply as a plain message with its sources and HR's contact, without the answer sections", () => {
    const message = "Varanda's policies don't cover this yet, so I'd rather not guess. HR is the best place to check.";
    const uncovered = { ...answer, notCovered: true, verdict: message, why: undefined, nextSteps: [], wellbeing: undefined, hrMessage: undefined };
    renderWithIntl(<AssistantReply message={uncovered} sourceHref={sourceHref} actions={{ situationId: "s1" }} />);

    expect(screen.getByText(message).tagName).toBe("P");
    expect(screen.getByRole("link", { name: "Temporary Staff, Brazil · §4" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "people.br@varanda.example" })).toHaveAttribute("href", "mailto:people.br@varanda.example");
    expect(screen.getByText(answer.hrContact!.text, { exact: false })).toBeInTheDocument();
    expect(screen.queryByText("Why:")).not.toBeInTheDocument();
    expect(screen.queryByText("Next steps")).not.toBeInTheDocument();
    expect(screen.queryByText("Message to HR")).not.toBeInTheDocument();
  });

  it("renders the nothing-to-answer-from reply as the message alone", () => {
    const message = "Your company's policies in Compass don't cover this yet, so I'd rather not guess.";
    const nothing = { id: "n1", role: "ASSISTANT", kind: "ANSWER", createdAt: answer.createdAt, route: "HR_ESCALATION", notCovered: true, verdict: message } as const;
    renderWithIntl(<AssistantReply message={nothing} sourceHref={sourceHref} actions={{ situationId: "s1" }} />);

    expect(screen.getByText(message)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "How Compass got here" })).not.toBeInTheDocument();
  });

  it("renders small talk as the web's own line in the manager's language, without answer sections, and copies it", async () => {
    const user = userEvent.setup();
    const thanks = { id: "t1", role: "ASSISTANT", kind: "SMALL_TALK", smallTalk: "ACKNOWLEDGEMENT", createdAt: answer.createdAt } as const;
    const { unmount } = renderWithIntl(<AssistantReply message={thanks} sourceHref={sourceHref} actions={{ situationId: "s1" }} />);

    expect(screen.getByText("You're welcome! If anything new comes up, just tell me.")).toBeInTheDocument();
    expect(screen.queryByText("Next steps")).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "How Compass got here" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Copy" }));
    expect(await navigator.clipboard.readText()).toBe("You're welcome! If anything new comes up, just tell me.");
    unmount();

    render(
      <NextIntlClientProvider locale="pt-BR" timeZone="UTC" messages={ptBR}>
        <AssistantReply message={thanks} sourceHref={sourceHref} actions="copy-only" />
      </NextIntlClientProvider>,
    );
    expect(screen.getByText("Por nada! Se surgir algo novo, é só me contar.")).toBeInTheDocument();
  });

  it("expands How Compass got here with the trace, and the pencil edits the context", async () => {
    const user = userEvent.setup();
    const onEditContext = vi.fn();
    renderWithIntl(<AssistantReply message={answer} sourceHref={sourceHref} actions={{ situationId: "s1" }} onEditContext={onEditContext} />);

    const toggle = screen.getByRole("button", { name: "How Compass got here" });
    expect(toggle).toHaveAttribute("aria-expanded", "false");
    await user.click(toggle);
    expect(toggle).toHaveAttribute("aria-expanded", "true");
    expect(screen.getByText("Carla Mendes · Brazil · Temporary")).toBeInTheDocument();
    expect(screen.getByText("Overridden · union agreement")).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: "Temporary Staff, Brazil · §4" })).toHaveLength(3);
    expect(screen.queryByRole("link", { name: "Global Leave Policy · §4" })).not.toBeInTheDocument();
    expect(screen.getByText("“Regra original.”")).toHaveAttribute("lang", "pt");
    expect(screen.getByText("v3 · effective Jan 1, 2026 · Portuguese original")).toBeInTheDocument();
    expect(screen.getByText("Can't see payroll.")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Change contract or location for this situation" }));
    expect(onEditContext).toHaveBeenCalled();
  });

  it("marks the translated assumption and override reason in the trace", async () => {
    const user = userEvent.setup();
    const translated: AssistantMessage = {
      ...answer,
      originals: [
        { field: "ASSUMPTION", index: 0, from: "pt", text: "Não vejo a folha de pagamento." },
        { field: "OVERRIDDEN_BECAUSE", index: 1, from: "fr", text: "accord syndical" },
      ],
    };
    renderWithIntl(<AssistantReply message={translated} sourceHref={sourceHref} actions={{ situationId: "s1" }} />);

    await user.click(screen.getByRole("button", { name: "How Compass got here" }));

    expect(screen.getByText("Translated from Portuguese")).toBeInTheDocument();
    expect(screen.getByText("Translated from French")).toBeInTheDocument();
  });

  it("marks a translated HR contact, in the answer and in an uncovered reply", () => {
    const original = { field: "HR_CONTACT", from: "pt", text: "Fale com o time de pessoas Brasil." } as const;
    const translated: AssistantMessage = { ...answer, originals: [original] };
    const { unmount } = renderWithIntl(<AssistantReply message={translated} sourceHref={sourceHref} actions={{ situationId: "s1" }} />);
    expect(within(screen.getAllByRole("listitem")[0]).getByText("Translated from Portuguese")).toBeInTheDocument();
    unmount();

    renderWithIntl(<AssistantReply message={{ ...translated, notCovered: true, nextSteps: [] }} sourceHref={sourceHref} actions={{ situationId: "s1" }} />);
    expect(screen.getByText("Translated from Portuguese")).toBeInTheDocument();
  });

  it("asks a clarifying question with chips and marks the chosen one", async () => {
    const user = userEvent.setup();
    const onChoose = vi.fn();
    const { rerender } = renderWithIntl(
      <AssistantReply message={clarify} sourceHref={sourceHref} actions={{ situationId: "s1" }} onChoose={onChoose} />,
    );
    const chips = within(screen.getByRole("group", { name: "Quick replies" }));
    await user.click(chips.getByRole("button", { name: "CLT" }));
    expect(onChoose).toHaveBeenCalledWith("CLT");

    rerender(<AssistantReply message={clarify} sourceHref={sourceHref} actions={{ situationId: "s1" }} chosen="CLT" />);
    expect(chips.getByRole("button", { name: "CLT" })).toHaveAttribute("aria-pressed", "true");
    expect(chips.getByRole("button", { name: "Apprentice" })).toBeDisabled();
  });

  it("offers Copy · Good · Bad · More: rates, clears and reports", async () => {
    const user = userEvent.setup();
    const writeText = vi.fn(async () => {});
    Object.defineProperty(navigator, "clipboard", { value: { writeText }, configurable: true });
    renderWithIntl(<AssistantReply message={answer} sourceHref={sourceHref} actions={{ situationId: "s1" }} />);

    const actions = within(screen.getByRole("group", { name: "Message actions" }));
    await user.click(actions.getByRole("button", { name: "Copy" }));
    expect(writeText).toHaveBeenCalledWith(expect.stringContaining("Keep Carla's current schedule"));
    expect(await screen.findByText("Copied")).toBeInTheDocument();

    const good = screen.getByRole("button", { name: "Good response" });
    await user.click(good);
    expect(good).toHaveAttribute("aria-pressed", "true");
    expect(rateMessage).toHaveBeenLastCalledWith("s1", "a1", "GOOD");
    await user.click(good);
    expect(rateMessage).toHaveBeenLastCalledWith("s1", "a1", "NONE");

    await user.click(screen.getByRole("button", { name: "More" }));
    await user.click(await screen.findByRole("menuitem", { name: "Report" }));
    expect(reportMessage).toHaveBeenCalledWith("s1", "a1");
    expect(await screen.findByText("Reported. Thanks.")).toBeInTheDocument();
  });

  it("rolls the rating back when saving fails", async () => {
    vi.mocked(rateMessage).mockResolvedValueOnce({ error: "boom" });
    const user = userEvent.setup();
    renderWithIntl(<AssistantReply message={answer} sourceHref={sourceHref} actions={{ situationId: "s1" }} />);
    const bad = screen.getByRole("button", { name: "Bad response" });
    await user.click(bad);
    expect(await screen.findByText("Something went wrong. Try again.")).toBeInTheDocument();
    expect(bad).toHaveAttribute("aria-pressed", "false");
  });

  it("offers Copy only in Preview", () => {
    renderWithIntl(<AssistantReply message={answer} sourceHref={sourceHref} actions="copy-only" />);
    expect(within(screen.getByRole("group", { name: "Message actions" })).getByRole("button", { name: "Copy" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Good response" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "More" })).not.toBeInTheDocument();
  });
});
