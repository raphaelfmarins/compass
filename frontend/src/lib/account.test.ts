import { initials } from "./account";

describe("initials", () => {
  it("takes the first letters of the first and last names", () => {
    expect(initials({ name: "Helena Souza" })).toBe("HS");
    expect(initials({ name: "  ana maria  ribeiro " })).toBe("AR");
  });

  it("uses one letter for a single name", () => {
    expect(initials({ name: "Helena" })).toBe("H");
  });

  it("falls back to the email, then to a placeholder", () => {
    expect(initials({ email: "helena@varanda.example" })).toBe("H");
    expect(initials({})).toBe("?");
  });
});
