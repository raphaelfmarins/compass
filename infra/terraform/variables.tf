variable "region" {
  type    = string
  default = "us-east-1"
}

variable "running" {
  description = "false scales every ECS service to 0 and stops the NAT instance (RDS is stopped by scripts/pause.sh)."
  type        = bool
  default     = true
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
  default = "auth.compass.vox-a.ai"
}

variable "cloudflare_strict_tls_rule" {
  description = "Create the Full (strict) TLS configuration rule for the web host; the token needs Config Rules: Edit."
  type        = bool
  default     = false
}

variable "github_repository" {
  type    = string
  default = "raphaelfmarins/compass"
}

variable "bedrock_inference_profile" {
  type    = string
  default = "us.anthropic.claude-haiku-5-5"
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
