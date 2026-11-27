import { z } from "zod";
import { findDemoUser } from "./demo-users";

export const emailSchema = z.string().trim().toLowerCase().max(254).pipe(z.email());

export type EmailRoute =
  | { kind: "password" }
  | { kind: "federated"; identityProvider: string }
  | { kind: "unknown" };

/** Decides how a (normalised) email signs in: demo password, the customer's Google via Cognito, or not at all. */
export function routeEmail(email: string, federatedDomains: Readonly<Record<string, string>>): EmailRoute {
  if (findDemoUser(email)) return { kind: "password" };
  const domain = email.slice(email.lastIndexOf("@") + 1);
  const identityProvider = Object.hasOwn(federatedDomains, domain) ? federatedDomains[domain] : undefined;
  return identityProvider ? { kind: "federated", identityProvider } : { kind: "unknown" };
}
