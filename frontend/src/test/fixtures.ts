import type { Change, PolicyFile, PolicyVersion } from "@/lib/api/types";

export function version(overrides: Partial<PolicyVersion> = {}): PolicyVersion {
  return {
    id: "v-live",
    number: 2,
    status: "LIVE",
    createdAt: "2026-11-12T10:00:00Z",
    countries: [
      { country: "BR", state: "LIVE" },
      { country: "FR", state: "LIVE" },
      { country: "US", state: "LIVE" },
    ],
    ...overrides,
  };
}

export function file(overrides: Partial<PolicyFile> = {}): PolicyFile {
  return {
    id: "f-1",
    name: "03-brasil-ferias-v4.docx",
    status: "PROCESSED",
    progress: 100,
    uploadedAt: "2026-11-27T09:00:00Z",
    sizeBytes: 240 * 1024,
    ruleCount: 12,
    ...overrides,
  };
}

export function change(overrides: Partial<Change> = {}): Change {
  return { type: "ADDED", topic: "TIME_OFF", ...overrides };
}
