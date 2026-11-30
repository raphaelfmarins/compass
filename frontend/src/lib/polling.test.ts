import { file } from "@/test/fixtures";
import { shouldPoll } from "./polling";

describe("shouldPoll", () => {
  it("polls while a file is queued or processing", () => {
    expect(shouldPoll([file(), file({ status: "QUEUED", progress: 0 })])).toBe(true);
    expect(shouldPoll([file({ status: "PROCESSING", progress: 50 })])).toBe(true);
  });

  it("stops when every file is processed or failed", () => {
    expect(shouldPoll([file(), file({ status: "FAILED" })])).toBe(false);
    expect(shouldPoll([])).toBe(false);
  });

  it("polls while the draft is being published, until it is live", () => {
    expect(shouldPoll([file()], true)).toBe(true);
    expect(shouldPoll([file()], false)).toBe(false);
  });
});
