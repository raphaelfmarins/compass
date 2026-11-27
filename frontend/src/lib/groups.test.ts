import { visibleGroups } from "./groups";

describe("visibleGroups", () => {
  const groups = ["a", "b", "c", "d", "e", "f", "g", "h"];

  it("shows the first five and counts the rest", () => {
    expect(visibleGroups(groups, false)).toEqual({ shown: ["a", "b", "c", "d", "e"], hidden: 3 });
  });

  it("shows all when expanded or short", () => {
    expect(visibleGroups(groups, true)).toEqual({ shown: groups, hidden: 0 });
    expect(visibleGroups(["a"], false)).toEqual({ shown: ["a"], hidden: 0 });
  });
});
