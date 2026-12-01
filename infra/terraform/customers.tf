# Customers from their secret-free files in config/customers (docs/customer-onboarding.md): the sign-in domain → company
# mapping (pre-token Lambda), the email domains that sign in with Google (auth service) and, per customer with a Google
# directory, an empty secret for its directory service-account key and admin subject, readable only by the api and
# workers.

locals {
  customers_dir = "${path.module}/../../config/customers"
  customers     = { for file in fileset(local.customers_dir, "*.yml") : trimsuffix(file, ".yml") => yamldecode(file("${local.customers_dir}/${file}")) }

  google_customers = { for id, customer in local.customers : id => customer if customer.directory.provider == "google" }

  # FEDERATED_COMPANIES of the pre-token Lambda: email domain = company id.
  federated_companies = join(",", flatten([for id, customer in local.customers : [for domain in customer.emailDomains : "${domain}=${id}"]]))
  # AUTH_FEDERATED_DOMAINS of the auth service: email domain = Cognito IdP, for customers that sign in with Google.
  federated_domains = join(",", flatten([for customer in values(local.google_customers) : [for domain in customer.emailDomains : "${domain}=${aws_cognito_identity_provider.google.provider_name}"]]))
}

# Fails the plan (a check block would only warn): the backend refuses to start on such a file too.
resource "terraform_data" "customer_files" {
  lifecycle {
    precondition {
      condition     = alltrue([for id, customer in local.customers : customer.id == id])
      error_message = "Each file in config/customers must be named <id>.yml after the id it holds."
    }
  }
}

# No value: the key and admin subject are stored by hand (docs/customer-onboarding.md). It never reaches Terraform state.
resource "aws_secretsmanager_secret" "directory" {
  for_each    = local.google_customers
  name        = each.value.directory.credentialsSecret
  description = "Google Directory secret of customer ${each.key}: {adminSubject, serviceAccountKey} JSON (set by hand)"
}

resource "aws_iam_role_policy" "directory_secrets" {
  for_each = length(local.google_customers) > 0 ? toset(["api", "workers"]) : toset([])
  name     = "directory-secrets"
  role     = aws_iam_role.task[each.key].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = "secretsmanager:GetSecretValue"
      Resource = [for secret in aws_secretsmanager_secret.directory : secret.arn]
    }]
  })
}

# The single Google Directory placeholder secret is replaced by one secret per customer; kept in AWS (delete it by hand).
removed {
  from = aws_secretsmanager_secret.google_directory_credentials
  lifecycle {
    destroy = false
  }
}
