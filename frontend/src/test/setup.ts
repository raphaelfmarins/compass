import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { afterEach } from "vitest";

// jsdom lacks the browser APIs Radix popovers and tooltips measure with.
globalThis.ResizeObserver ??= class {
  observe() {}
  unobserve() {}
  disconnect() {}
};
Element.prototype.hasPointerCapture ??= () => false;
Element.prototype.scrollIntoView ??= () => {};
// Desktop layout unless a test sets `phoneLayout`.
globalThis.matchMedia ??= ((query: string) => ({
  matches: (globalThis as { phoneLayout?: boolean }).phoneLayout === true && query.includes("max-width"),
  media: query,
  addEventListener: () => {},
  removeEventListener: () => {},
})) as unknown as typeof matchMedia;

afterEach(cleanup);
