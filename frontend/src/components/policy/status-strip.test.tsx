import { screen } from "@testing-library/react";
import { file } from "@/test/fixtures";
import { renderWithIntl } from "@/test/render";
import { StatusStrip } from "./status-strip";

describe("StatusStrip", () => {
  const strip = () => screen.getByRole("region", { name: "Policy status" });

  it("shows processing progress", () => {
    renderWithIntl(<StatusStrip files={[file(), file({ id: "f-2", status: "PROCESSING", progress: 50 })]} />);
    expect(strip()).toHaveTextContent("Processing policy · 1 of 2 files");
    expect(screen.getByRole("progressbar", { name: "Processing policy · 1 of 2 files" })).toHaveAttribute("aria-valuenow", "75");
    expect(strip()).toHaveTextContent("75%");
  });

  it("shows ready at 100%", () => {
    renderWithIntl(<StatusStrip files={[file(), file({ id: "f-2" })]} />);
    expect(strip()).toHaveTextContent("Ready to publish · 2 files");
    expect(strip()).toHaveTextContent("100%");
  });

  it("counts files with no rules in the warning tone", () => {
    renderWithIntl(<StatusStrip files={[file(), file({ id: "f-2", ruleCount: 0 })]} />);
    expect(strip()).toHaveTextContent("Ready to publish · 2 files · 1 with no rules");
    expect(screen.getByText("1 with no rules")).toHaveClass("text-draft-foreground");
  });

  it("says file in the singular", () => {
    renderWithIntl(<StatusStrip files={[file()]} />);
    expect(strip()).toHaveTextContent("Ready to publish · 1 file");
  });

  it("shows the publishing progress while the draft is being published", () => {
    renderWithIntl(<StatusStrip files={[file(), file({ id: "f-2" })]} publishProgress={60} />);
    expect(strip()).toHaveTextContent("Publishing policy");
    expect(strip()).not.toHaveTextContent("Ready to publish");
    expect(screen.getByRole("progressbar", { name: "Publishing policy" })).toHaveAttribute("aria-valuenow", "60");
    expect(strip()).toHaveTextContent("60%");
  });

  it("shows blocked files in the error tone without a percentage", () => {
    renderWithIntl(<StatusStrip files={[file(), file({ id: "f-2", status: "BLOCKED", progress: 40 })]} />);
    expect(strip()).toHaveTextContent("Ready · 1 of 2 files · 1 blocked");
    expect(screen.getByText("1 blocked")).toHaveClass("text-removed-foreground");
    expect(screen.getByRole("progressbar", { name: "1 of 2 files ready, 1 blocked" })).toBeInTheDocument();
    expect(strip()).not.toHaveTextContent("%");
  });
});
