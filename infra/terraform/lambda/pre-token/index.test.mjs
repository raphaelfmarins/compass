// Run: node --test infra/terraform/lambda/pre-token/
import assert from "node:assert/strict";
import { test } from "node:test";

process.env.FEDERATED_COMPANIES = "Acme.com = acme, beta.io=beta";
const { companyFor, handler } = await import("./index.mjs");

const event = (userAttributes) => ({ request: { userAttributes }, response: {} });

test("demo users keep their company attribute", () => {
  assert.equal(companyFor({ "custom:company_id": "varanda", email: "admin@varanda.example" }), "varanda");
});

test("federated users get the company of their email domain, case-insensitively", () => {
  assert.equal(companyFor({ email: "ana@ACME.com" }), "acme");
});

test("users without a company are unknown", () => {
  assert.equal(companyFor({ email: "someone@other.org" }), undefined);
  assert.equal(companyFor({}), undefined);
});

test("adds company id, name and email to access and ID tokens", async () => {
  const result = await handler(event({ "custom:company_id": "varanda", name: "Demo admin", email: "admin@varanda.example" }));
  const expected = { "custom:company_id": "varanda", name: "Demo admin", email: "admin@varanda.example" };
  assert.deepEqual(result.response.claimsAndScopeOverrideDetails.accessTokenGeneration.claimsToAddOrOverride, expected);
  assert.deepEqual(result.response.claimsAndScopeOverrideDetails.idTokenGeneration.claimsToAddOrOverride, expected);
});

test("omits name and email when the user has none", async () => {
  const result = await handler(event({ "custom:company_id": "beta" }));
  assert.deepEqual(result.response.claimsAndScopeOverrideDetails.accessTokenGeneration.claimsToAddOrOverride, {
    "custom:company_id": "beta",
  });
});

test("denies users without a company with ACCESS_REVOKED", async () => {
  await assert.rejects(handler(event({ email: "x@other.org" })), /ACCESS_REVOKED/);
});
