import en from "../../messages/en-US.json";
import fr from "../../messages/fr-FR.json";
import pt from "../../messages/pt-BR.json";

/** Dotted paths of every leaf message. */
function keys(messages: object, prefix = ""): string[] {
  return Object.entries(messages).flatMap(([key, value]) =>
    typeof value === "object" ? keys(value, `${prefix}${key}.`) : [`${prefix}${key}`],
  );
}

describe("translations", () => {
  it.each([
    ["pt-BR", pt],
    ["fr-FR", fr],
  ])("%s translates every message of the namespaces it ships", (_, messages) => {
    const shipped = Object.keys(messages) as (keyof typeof en)[];
    expect(shipped).toEqual(["session", "common", "manager"]);
    for (const namespace of shipped) expect(keys(messages[namespace as keyof typeof messages]).sort()).toEqual(keys(en[namespace]).sort());
  });
});
