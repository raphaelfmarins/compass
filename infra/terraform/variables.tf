variable "region" {
  type    = string
  default = "us-east-1"
}

variable "running" {
  description = "false scales every ECS service to 0 and stops the NAT instance (RDS is stopped by scripts/pause.sh)."
  type        = bool
  default     = true
}

variable "alert_email" {
  description = "Tech team address subscribed to the alerts topic (ALERT_EMAIL in .env; secret ALERT_EMAIL in CI). Empty: no alert is delivered."
  type        = string
  default     = ""
  sensitive   = true

  validation {
    condition     = var.alert_email == "" || can(regex("^[^@\\s]+@[^@\\s]+$", var.alert_email))
    error_message = "alert_email (ALERT_EMAIL) must be an email address, or empty to deliver no alerts."
  }
}

variable "zone_name" {
  type    = string
  default = "vox-a.ai"
}

variable "web_host" {
  type    = string
  default = "compass.vox-a.ai"
}

variable "auth_host" {
  type    = string
  default = "auth.vox-a.ai"
}

# The repo uses GitHub's immutable OIDC subjects (owner and repo ids), so tokens don't carry the plain name.
# Read it with: gh api repos/<owner>/<repo>/actions/oidc/customization/sub
variable "github_oidc_subject_prefix" {
  type    = string
  default = "repo:raphaelfmarins@1062495/compass@1473056530"
}

# Claude Haiku 4.5 instead of the latest Haiku 5.5: Bedrock denies 5.5 for this account
# ("not available for this account") even with the Marketplace agreement accepted on 2026-11-29.
# An AWS Support case asks for access; switch back to us.anthropic.claude-haiku-5-5 once granted.
variable "bedrock_inference_profile" {
  type    = string
  default = "us.anthropic.claude-haiku-4-5-20251001-v1:0"
}

# True once scripts/set-anthropic-key.sh has stored a value in compass/anthropic-api-key: api and workers then get
# it as ANTHROPIC_API_KEY. Which model steps use the Anthropic API is a backend feature flag, not Terraform.
variable "anthropic_api_key_set" {
  type    = bool
  default = false
}

# AWS managed DNS Firewall domain lists have region-specific ids:
# aws route53resolver list-firewall-domain-lists (name AWSManagedDomainsAggregateThreatList; us-east-1 id checked 2026-11-28).
variable "dns_firewall_threat_list_id" {
  type    = string
  default = "rslvr-fdl-15f4860b1ad54ead"
}

variable "federated_domains" {
  description = "AUTH_FEDERATED_DOMAINS for the auth service: email domain = Cognito IdP name, comma-separated."
  type        = string
  default     = ""
}

variable "federated_companies" {
  description = "Email domain = company id for federated users, comma-separated (read by the pre-token Lambda)."
  type        = string
  default     = ""
}
