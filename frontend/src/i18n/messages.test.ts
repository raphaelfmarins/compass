import en from "../../messages/en-US.json";
import fr from "../../messages/fr-FR.json";
import pt from "../../messages/pt-BR.json";

/** Dotted paths of every leaf message. */
function keys(messages: object, prefix = ""): string[] {
  return Object.entries(messages).flatMap(([key, value]) =>
    typeof value === "object" ? keys(value, `${prefix}${key}.`) : [`${prefix}${key}`],
  );
}

/** Placeholder and argument names used by an ICU message ("{count, plural, ...}" → "count"). */
function argumentsOf(message: string): string[] {
  return [...new Set([...message.matchAll(/\{\s*(\w+)\s*[,}]/g)].map(([, name]) => name))].sort();
}

function messageAt(messages: object, path: string): string {
  return path.split(".").reduce<unknown>((node, key) => (node as Record<string, unknown>)[key], messages) as string;
}

describe("translations", () => {
  it.each([
    ["pt-BR", pt],
    ["fr-FR", fr],
  ])("%s translates every message of the Manager and Admin apps", (_, messages) => {
    expect(keys(messages).sort()).toEqual(keys(en).sort());
  });

  it.each([
    ["pt-BR", pt],
    ["fr-FR", fr],
  ])("%s keeps every placeholder", (_, messages) => {
    for (const path of keys(en)) {
      const english = argumentsOf(messageAt(en, path)).filter((name) => !/^[A-Z]/.test(name));
      expect({ path, args: argumentsOf(messageAt(messages, path)).filter((name) => english.includes(name)) }).toEqual({ path, args: english });
    }
  });
});
