import { act, render, screen } from "@testing-library/react";
import { Bone, Skeleton, SKELETON_DELAY_MS } from "./skeleton";

describe("Skeleton", () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  const renderSkeleton = () =>
    render(
      <Skeleton>
        <Bone className="h-10" />
        <span>placeholder</span>
      </Skeleton>,
    );

  it("shows nothing while data takes less than the delay", () => {
    renderSkeleton();
    act(() => vi.advanceTimersByTime(SKELETON_DELAY_MS - 1));
    expect(screen.queryByText("placeholder")).not.toBeInTheDocument();
  });

  it("appears once loading takes longer than the delay", () => {
    renderSkeleton();
    act(() => vi.advanceTimersByTime(SKELETON_DELAY_MS));
    expect(screen.getByText("placeholder")).toBeInTheDocument();
  });

  it("never appears when unmounted before the delay", () => {
    const { unmount } = renderSkeleton();
    unmount();
    expect(() => act(() => vi.advanceTimersByTime(SKELETON_DELAY_MS))).not.toThrow();
  });
});
