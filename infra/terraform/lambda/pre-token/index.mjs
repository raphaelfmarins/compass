// Cognito pre-token-generation trigger (event V2_0): adds the claims the api reads to access and ID tokens.
// FEDERATED_COMPANIES (email domain = company id) is built by Terraform from config/customers. Roles are not set here:
// the api reads them from each company's directory (demo users keep cognito:groups). Throwing with ACCESS_REVOKED
// fails the sign-in or refresh, which the auth service reports as access_revoked.

const parsePairs = (value) =>
  Object.fromEntries(
    (value ?? "")
      .split(",")
      .map((pair) => pair.split("=").map((part) => part.trim().toLowerCase()))
      .filter(([domain, company]) => domain && company),
  );

const federatedCompanies = parsePairs(process.env.FEDERATED_COMPANIES);

export const companyFor = (attributes) => {
  if (attributes["custom:company_id"]) return attributes["custom:company_id"];
  const domain = (attributes.email ?? "").split("@")[1]?.toLowerCase();
  return domain ? federatedCompanies[domain] : undefined;
};

export const handler = async (event) => {
  const attributes = event.request.userAttributes ?? {};
  const companyId = companyFor(attributes);
  if (!companyId) throw new Error("ACCESS_REVOKED: no company for this user");

  // name and email are shown in the web app's account menu (Cognito access tokens carry neither natively).
  const claims = {
    "custom:company_id": companyId,
    ...(attributes.name ? { name: attributes.name } : {}),
    ...(attributes.email ? { email: attributes.email } : {}),
  };
  event.response = {
    claimsAndScopeOverrideDetails: {
      idTokenGeneration: { claimsToAddOrOverride: claims },
      accessTokenGeneration: { claimsToAddOrOverride: claims },
    },
  };
  return event;
};
