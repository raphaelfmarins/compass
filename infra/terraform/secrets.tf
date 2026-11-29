# Secrets injected into the ECS tasks. Generated values use ephemeral resources and write-only
# arguments, so they never reach Terraform state.

data "aws_caller_identity" "current" {}

resource "aws_secretsmanager_secret" "db" {
  name        = "${local.name}/db"
  description = "PostgreSQL master credentials (username, password)"
}

ephemeral "random_password" "db" {
  length  = 32
  special = false
}

resource "aws_secretsmanager_secret_version" "db" {
  secret_id                = aws_secretsmanager_secret.db.id
  secret_string_wo         = jsonencode({ username = "compass", password = ephemeral.random_password.db.result })
  secret_string_wo_version = 1
}

ephemeral "aws_secretsmanager_secret_version" "db" {
  secret_id  = aws_secretsmanager_secret.db.id
  depends_on = [aws_secretsmanager_secret_version.db]
}

resource "aws_secretsmanager_secret" "auth_secret" {
  name        = "${local.name}/auth-secret"
  description = "AUTH_SECRET of the auth service"
}

ephemeral "random_password" "auth_secret" {
  length  = 48
  special = false
}

resource "aws_secretsmanager_secret_version" "auth_secret" {
  secret_id                = aws_secretsmanager_secret.auth_secret.id
  secret_string_wo         = ephemeral.random_password.auth_secret.result
  secret_string_wo_version = 1
}

resource "aws_secretsmanager_secret" "cognito_client_secret" {
  name        = "${local.name}/auth-cognito-client-secret"
  description = "Client secret of the Cognito app client used by the auth service"
}

resource "aws_secretsmanager_secret_version" "cognito_client_secret" {
  secret_id     = aws_secretsmanager_secret.cognito_client_secret.id
  secret_string = aws_cognito_user_pool_client.auth.client_secret
}

resource "aws_secretsmanager_secret" "temporal_api_key" {
  name        = "${local.name}/temporal-api-key"
  description = "Temporal Cloud API key of the compass-services service account"
}

resource "aws_secretsmanager_secret_version" "temporal_api_key" {
  secret_id     = aws_secretsmanager_secret.temporal_api_key.id
  secret_string = temporalcloud_apikey.compass.token
}

# Placeholder: the Google Directory service account JSON is added later; services run with DIRECTORY_PROVIDER=configured.
resource "aws_secretsmanager_secret" "google_directory_credentials" {
  name        = "${local.name}/google-directory-credentials"
  description = "Google Directory service account key JSON (not set yet)"
}

# Anthropic API key, for a model step whose provider flag is anthropic. Its value is set outside Terraform by
# scripts/set-anthropic-key.sh, so it never reaches state; injected only once anthropic_api_key_set is true.
resource "aws_secretsmanager_secret" "anthropic_api_key" {
  name        = "${local.name}/anthropic-api-key"
  description = "Anthropic API key used when a model step's provider flag is anthropic"
}
