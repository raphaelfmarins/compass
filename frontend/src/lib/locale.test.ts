import { isLocale, localizedPath, resolveLocale } from "./locale";

describe("localizedPath", () => {
  it("prefixes the hidden locale segment", () => {
    expect(localizedPath("/", "pt-BR")).toBe("/pt-BR");
    expect(localizedPath("/situations/1", "fr-FR")).toBe("/fr-FR/situations/1");
  });
});
import { moveIndex } from "./move-index";

describe("resolveLocale", () => {
  it("keeps a supported locale", () => {
    expect(resolveLocale("pt-BR")).toBe("pt-BR");
    expect(isLocale("fr-FR")).toBe(true);
  });

  it("falls back to en-US", () => {
    expect(resolveLocale(undefined)).toBe("en-US");
    expect(resolveLocale("de-DE")).toBe("en-US");
  });
});

describe("moveIndex", () => {
  it("moves and wraps around", () => {
    expect(moveIndex(0, 1, 3)).toBe(1);
    expect(moveIndex(2, 1, 3)).toBe(0);
    expect(moveIndex(0, -1, 3)).toBe(2);
  });

  it("stays at 0 in an empty list", () => {
    expect(moveIndex(0, 1, 0)).toBe(0);
  });
});
