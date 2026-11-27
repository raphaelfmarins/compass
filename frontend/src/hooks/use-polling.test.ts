import { renderHook } from "@testing-library/react";
import { usePolling } from "./use-polling";

describe("usePolling", () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it("ticks while active and stops when inactive", () => {
    const onTick = vi.fn();
    const { rerender } = renderHook(({ active }) => usePolling(active, 1000, onTick), { initialProps: { active: true } });

    vi.advanceTimersByTime(2500);
    expect(onTick).toHaveBeenCalledTimes(2);

    rerender({ active: false });
    vi.advanceTimersByTime(5000);
    expect(onTick).toHaveBeenCalledTimes(2);
  });
});
