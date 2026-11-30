# One shared user pool: Google federation per customer plus the demo users of the fictional customer.
# Contract: auth/README.md ("Cognito setup").

locals {
  demo_company_id = "varanda"
  demo_users = {
    admin   = { email = "admin@varanda.example", name = "Demo admin", group = "ADMIN" }
    manager = { email = "manager@varanda.example", name = "Demo manager", group = "MANAGER" }
  }
}

resource "aws_cognito_user_pool" "main" {
  name                     = local.name
  user_pool_tier           = "ESSENTIALS" # V2_0 pre-token events (access token claims) need Essentials
  username_attributes      = ["email"]
  auto_verified_attributes = ["email"]
  deletion_protection      = "ACTIVE"

  admin_create_user_config {
    allow_admin_create_user_only = true
  }

  password_policy {
    minimum_length    = 14
    require_lowercase = true
    require_uppercase = true
    require_numbers   = true
    require_symbols   = false
  }

  schema {
    name                     = "company_id"
    attribute_data_type      = "String"
    mutable                  = true
    developer_only_attribute = false
    string_attribute_constraints {
      min_length = 1
      max_length = 64
    }
  }

  lambda_config {
    pre_token_generation_config {
      lambda_arn     = aws_lambda_function.pre_token.arn
      lambda_version = "V2_0"
    }
  }

  lifecycle {
    ignore_changes = [schema] # Cognito cannot change attributes after creation
  }
}

resource "aws_cognito_user_pool_domain" "main" {
  domain       = "compass-voxa"
  user_pool_id = aws_cognito_user_pool.main.id
}

# Google OAuth client from Secrets Manager (loaded from .env by scripts/load-secrets.sh).
data "aws_secretsmanager_secret_version" "google_oauth" {
  secret_id = "${local.name}/google-oauth"
}

resource "aws_cognito_identity_provider" "google" {
  user_pool_id  = aws_cognito_user_pool.main.id
  provider_name = "Google"
  provider_type = "Google"

  provider_details = {
    client_id        = jsondecode(data.aws_secretsmanager_secret_version.google_oauth.secret_string).client_id
    client_secret    = jsondecode(data.aws_secretsmanager_secret_version.google_oauth.secret_string).client_secret
    authorize_scopes = "openid email profile"
  }

  attribute_mapping = {
    email    = "email"
    name     = "name"
    username = "sub"
  }

  lifecycle {
    ignore_changes = [provider_details["attributes_url"], provider_details["attributes_url_add_attributes"], provider_details["authorize_url"], provider_details["oidc_issuer"], provider_details["token_request_method"], provider_details["token_url"]]
  }
}

resource "aws_cognito_user_pool_client" "auth" {
  name                                 = "${local.name}-auth"
  user_pool_id                         = aws_cognito_user_pool.main.id
  generate_secret                      = true
  allowed_oauth_flows_user_pool_client = true
  allowed_oauth_flows                  = ["code"]
  allowed_oauth_scopes                 = ["openid", "email", "profile"]
  callback_urls                        = ["https://${var.auth_host}/api/auth/callback/cognito"]
  logout_urls                          = ["https://${var.auth_host}/sign-in"]
  supported_identity_providers         = ["COGNITO", aws_cognito_identity_provider.google.provider_name]
  explicit_auth_flows                  = ["ALLOW_USER_PASSWORD_AUTH"]
  prevent_user_existence_errors        = "ENABLED"
  enable_token_revocation              = true
  read_attributes                      = ["email", "email_verified", "name", "custom:company_id"]
  write_attributes                     = ["email", "name"]

  access_token_validity  = 60
  id_token_validity      = 60
  refresh_token_validity = 7
  token_validity_units {
    access_token  = "minutes"
    id_token      = "minutes"
    refresh_token = "days"
  }

  refresh_token_rotation {
    feature                    = "ENABLED"
    retry_grace_period_seconds = 60
  }
}

resource "aws_cognito_user_group" "role" {
  for_each     = toset(["ADMIN", "MANAGER"])
  name         = each.key
  user_pool_id = aws_cognito_user_pool.main.id
}

# Passwords are set by scripts/set-demo-passwords.sh and kept only in Secrets Manager (compass/demo-users).
resource "aws_cognito_user" "demo" {
  for_each       = local.demo_users
  user_pool_id   = aws_cognito_user_pool.main.id
  username       = each.value.email
  message_action = "SUPPRESS"
  attributes = {
    email               = each.value.email
    email_verified      = "true"
    name                = each.value.name
    "custom:company_id" = local.demo_company_id
  }

  lifecycle {
    # The provider does not read custom attributes back, so custom:company_id shows as a perpetual diff.
    ignore_changes = [password, temporary_password, attributes]
  }
}

resource "aws_cognito_user_in_group" "demo" {
  for_each     = local.demo_users
  user_pool_id = aws_cognito_user_pool.main.id
  username     = aws_cognito_user.demo[each.key].sub
  group_name   = aws_cognito_user_group.role[each.value.group].name
}

# Pre-token-generation trigger: company id and name claims.
data "archive_file" "pre_token" {
  type        = "zip"
  source_file = "${path.module}/lambda/pre-token/index.mjs"
  output_path = "${path.module}/.build/pre-token.zip"
}

resource "aws_iam_role" "pre_token" {
  name = "${local.name}-pre-token"
  assume_role_policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}

resource "aws_iam_role_policy_attachment" "pre_token_logs" {
  role       = aws_iam_role.pre_token.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AWSLambdaBasicExecutionRole"
}

resource "aws_cloudwatch_log_group" "pre_token" {
  name              = "/aws/lambda/${local.name}-pre-token"
  retention_in_days = 14
}

resource "aws_lambda_function" "pre_token" {
  function_name    = "${local.name}-pre-token"
  role             = aws_iam_role.pre_token.arn
  runtime          = "nodejs24.x"
  architectures    = ["arm64"]
  handler          = "index.handler"
  filename         = data.archive_file.pre_token.output_path
  source_code_hash = data.archive_file.pre_token.output_base64sha256
  timeout          = 5
  memory_size      = 128

  environment {
    variables = { FEDERATED_COMPANIES = local.federated_companies } # customers.tf
  }

  depends_on = [aws_cloudwatch_log_group.pre_token]
}

resource "aws_lambda_permission" "cognito" {
  statement_id  = "AllowCognito"
  action        = "lambda:InvokeFunction"
  function_name = aws_lambda_function.pre_token.function_name
  principal     = "cognito-idp.amazonaws.com"
  source_arn    = aws_cognito_user_pool.main.arn
}
