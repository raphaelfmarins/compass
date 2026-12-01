import { render, screen } from "@testing-library/react";
import { useLinkStatus } from "next/link";
import { LinkPending, NavigationPendingProvider, PendingContent } from "./navigation-pending";

vi.mock("next/link", () => ({ useLinkStatus: vi.fn(() => ({ pending: false })) }));

function Screen({ spinner }: { spinner?: boolean }) {
  return (
    <NavigationPendingProvider>
      <a href="#live">
        Live
        <LinkPending spinner={spinner} />
      </a>
      <PendingContent fallback={<p>Loading skeleton</p>}>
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

    expect(screen.getByText("Rules of the selected version")).toBeInTheDocument();
    expect(container.querySelector("[data-pending]")).toBeNull();
  });

  it("spins in the clicked card at once and shows the content's skeleton until the navigation ends", () => {
    pending(true);
    const { container, rerender } = render(<Screen spinner />);

    expect(screen.getByRole("link", { name: "Live" }).querySelector("[data-pending]")).not.toBeNull();
    expect(screen.getByText("Loading skeleton")).toBeInTheDocument();
    expect(screen.queryByText("Rules of the selected version")).not.toBeInTheDocument();

    pending(false);
    rerender(<Screen spinner />);

    expect(container.querySelector("[data-pending]")).toBeNull();
    expect(screen.getByText("Rules of the selected version")).toBeInTheDocument();
  });

  it("a tab without a spinner still shows the content's skeleton while it navigates", () => {
    pending(true);
    const { container } = render(<Screen />);

    expect(container.querySelector("[data-pending]")).toBeNull();
    expect(screen.getByText("Loading skeleton")).toBeInTheDocument();
  });
});
