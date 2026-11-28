import type { Account } from "./token";

/** Avatar initials: first and last name, else the email's first letter. */
export function initials({ name, email }: Account): string {
  const words = name?.trim().split(/\s+/).filter(Boolean) ?? [];
  const letters = words.length > 1 ? [words[0], words[words.length - 1]] : words.length === 1 ? words : [email ?? "?"];
  return letters.map((word) => word[0]).join("").toUpperCase();
}
