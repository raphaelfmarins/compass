import { applyGroupChange, visibleGroups } from "./groups";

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

describe("applyGroupChange", () => {
  const br = { email: "br@x.example", name: "br@x.example", memberCount: 3 };
  const fr = { email: "fr@x.example", name: "fr@x.example", memberCount: 5 };

  it("removes a disabled group", () => {
    expect(applyGroupChange([br, fr], { disable: "br@x.example" })).toEqual([fr]);
  });

  it("appends enabled groups once", () => {
    expect(applyGroupChange([br], { enable: [br, fr] })).toEqual([br, fr]);
  });
});
