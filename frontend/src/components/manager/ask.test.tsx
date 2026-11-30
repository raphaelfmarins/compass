import { act, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Activity } from "react";
import { answer } from "@/test/manager-fixtures";
import { renderWithIntl } from "@/test/render";
import { AskComposer } from "./ask";

const push = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ push }) }));
vi.mock("@/app/[locale]/(manager)/actions", () => ({ refreshManager: vi.fn(async () => {}) }));

/** With Cache Components, Next keeps a visited route mounted in a hidden <Activity> and shows it again on return. */
function AskRoute({ visible }: { visible: boolean }) {
  return (
    <Activity mode={visible ? "visible" : "hidden"}>
      <AskComposer />
    </Activity>
  );
}

const sse = (events: string) => new Response(events, { headers: { "Content-Type": "text/event-stream" } });

beforeEach(() => push.mockClear());

describe("AskComposer", () => {
  it("shows the message and progress, then opens the new situation once the reply is in", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () =>
        sse(
          `event: situation\ndata: {"id":"s1"}\n\nevent: progress\ndata: {"step":"RETRIEVAL"}\n\nevent: message\ndata: ${JSON.stringify(answer)}\n\n`,
        ),
      ),
    );
    const user = userEvent.setup();
    renderWithIntl(<AskRoute visible />);
    await user.type(screen.getByRole("textbox", { name: "Describe the situation" }), "hi{Enter}");

    expect(screen.getByText("hi")).toBeInTheDocument();
    await waitFor(() => expect(push).toHaveBeenCalledWith("/situations/s1"));
  });

  it("starts clean when the manager comes back to it after the situation opened", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () =>
        sse(
          `event: situation\ndata: {"id":"s1"}\n\nevent: progress\ndata: {"step":"RETRIEVAL"}\n\nevent: message\ndata: ${JSON.stringify(answer)}\n\n`,
        ),
      ),
    );
    const user = userEvent.setup();
    const { rerender } = renderWithIntl(<AskRoute visible />);
    await user.type(screen.getByRole("textbox", { name: "Describe the situation" }), "hi{Enter}");
    await waitFor(() => expect(push).toHaveBeenCalledWith("/situations/s1"));

    rerender(<AskRoute visible={false} />);
    rerender(<AskRoute visible />);

    expect(screen.queryByText("hi")).not.toBeInTheDocument();
    expect(screen.queryByRole("status")).not.toBeInTheDocument();
    expect(screen.getByRole("textbox", { name: "Describe the situation" })).toHaveValue("");
  });

  it("stops a reply still streaming when the manager leaves, and does not open it later", async () => {
    let signal: AbortSignal | undefined;
    let respond: (response: Response) => void = () => {};
    vi.stubGlobal(
      "fetch",
      vi.fn((_url: string, init: RequestInit) => {
        signal = init.signal ?? undefined;
        return new Promise<Response>((resolve) => (respond = resolve));
      }),
    );
    const user = userEvent.setup();
    const { rerender } = renderWithIntl(<AskRoute visible />);
    await user.type(screen.getByRole("textbox", { name: "Describe the situation" }), "hi{Enter}");

    rerender(<AskRoute visible={false} />);
    expect(signal?.aborted).toBe(true);
    await act(async () => respond(sse(`event: situation\ndata: {"id":"s1"}\n\n`)));
    rerender(<AskRoute visible />);

    expect(push).not.toHaveBeenCalled();
    expect(screen.queryByText("hi")).not.toBeInTheDocument();
    expect(screen.getByRole("textbox", { name: "Describe the situation" })).toHaveValue("");
  });
});
