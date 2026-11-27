output "web_url" {
  value = "https://${var.web_host}"
}

output "auth_url" {
  value = "https://${var.auth_host}"
}

output "google_redirect_uri" {
  description = "Authorized redirect URI to register in the Google Cloud OAuth client"
  value       = "https://${aws_cognito_user_pool_domain.main.domain}.auth.${var.region}.amazoncognito.com/oauth2/idpresponse"
}

output "user_pool_id" {
  value = aws_cognito_user_pool.main.id
}

output "temporal_namespace" {
  value = temporalcloud_namespace.compass.id
}

output "temporal_grpc_address" {
  value = temporalcloud_namespace.compass.endpoints.grpc_address
}

output "github_deploy_role_arn" {
  value = aws_iam_role.github_deploy.arn
}

output "github_plan_role_arn" {
  value = aws_iam_role.github_plan.arn
}

output "github_infra_role_arn" {
  value = aws_iam_role.github_infra.arn
}

output "policy_files_bucket" {
  value = aws_s3_bucket.policy_files.bucket
}
