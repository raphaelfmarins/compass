import { render, screen } from "@testing-library/react";
import { useLinkStatus } from "next/link";
import { LinkPending, NavigationPendingProvider, PendingContent } from "./navigation-pending";

vi.mock("next/link", () => ({ useLinkStatus: vi.fn(() => ({ pending: false })) }));

/** A version card above the content, and a topic link inside it (the sidebar). */
function Screen({ spinner, linkInside = false }: { spinner?: boolean; linkInside?: boolean }) {
  return (
    <NavigationPendingProvider>
      <a href="#live">
        Live
        {!linkInside && <LinkPending spinner={spinner} />}
      </a>
      <PendingContent fallback={<p>Loading skeleton</p>}>
        <a href="#topic">
          Overtime
          {linkInside && <LinkPending />}
        </a>
        <p>Rules of the selected version</p>
      </PendingContent>
    </NavigationPendingProvider>
  );
}

const pending = (value: boolean) => vi.mocked(useLinkStatus).mockReturnValue({ pending: value });

describe("navigation pending", () => {
  it("shows the content and no spinner while no link navigates", () => {
    pending(false);
    const { container } = render(<Screen spinner />);

    expect(screen.getByText("Rules of the selected version")).toBeVisible();
    expect(screen.queryByText("Loading skeleton")).not.toBeInTheDocument();
    expect(container.querySelector("[data-pending]")).toBeNull();
  });

  it("spins in the clicked card at once and shows the content's skeleton until the navigation ends", () => {
    pending(true);
    const { container, rerender } = render(<Screen spinner />);

    expect(screen.getByRole("link", { name: "Live" }).querySelector("[data-pending]")).not.toBeNull();
    expect(screen.getByText("Loading skeleton")).toBeInTheDocument();
    expect(screen.getByText("Rules of the selected version")).not.toBeVisible();

    pending(false);
    rerender(<Screen spinner />);

    expect(container.querySelector("[data-pending]")).toBeNull();
    expect(screen.queryByText("Loading skeleton")).not.toBeInTheDocument();
    expect(screen.getByText("Rules of the selected version")).toBeVisible();
  });

  it("a tab without a spinner still shows the content's skeleton while it navigates", () => {
    pending(true);
    const { container } = render(<Screen />);

    expect(container.querySelector("[data-pending]")).toBeNull();
    expect(screen.getByText("Loading skeleton")).toBeInTheDocument();
  });

  it("a link inside the content keeps the skeleton for its whole navigation", () => {
    pending(true);
    const { rerender } = render(<Screen linkInside />);
    rerender(<Screen linkInside />);

    expect(screen.getByText("Loading skeleton")).toBeInTheDocument();
    expect(screen.getByText("Rules of the selected version")).not.toBeVisible();
  });
});
