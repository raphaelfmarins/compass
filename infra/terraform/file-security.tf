# File security checks the workers run on every uploaded policy file (docs/architecture-decisions.md, File security):
# GuardDuty malware scan, Bedrock Guardrails prompt-attack filter, and Route 53 Resolver DNS Firewall for links.

# --- Malware: GuardDuty Malware Protection for S3 tags each new object with GuardDutyMalwareScanStatus ---

resource "aws_iam_role" "malware_protection" {
  name = "${local.name}-malware-protection"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "malware-protection-plan.guardduty.amazonaws.com" }
      Action    = "sts:AssumeRole"
    }]
  })
}

# Permissions from the GuardDuty guide "Create or update IAM role policy".
resource "aws_iam_role_policy" "malware_protection" {
  name = "malware-protection-s3"
  role = aws_iam_role.malware_protection.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid       = "AllowManagedRuleToSendS3EventsToGuardDuty"
        Effect    = "Allow"
        Action    = ["events:PutRule", "events:DeleteRule", "events:PutTargets", "events:RemoveTargets"]
        Resource  = "arn:aws:events:${var.region}:${data.aws_caller_identity.current.account_id}:rule/DO-NOT-DELETE-AmazonGuardDutyMalwareProtectionS3*"
        Condition = { StringLike = { "events:ManagedBy" = "malware-protection-plan.guardduty.amazonaws.com" } }
      },
      {
        Sid      = "AllowGuardDutyToMonitorEventBridgeManagedRule"
        Effect   = "Allow"
        Action   = ["events:DescribeRule", "events:ListTargetsByRule"]
        Resource = "arn:aws:events:${var.region}:${data.aws_caller_identity.current.account_id}:rule/DO-NOT-DELETE-AmazonGuardDutyMalwareProtectionS3*"
      },
      {
        Sid      = "AllowPostScanTag"
        Effect   = "Allow"
        Action   = ["s3:PutObjectTagging", "s3:GetObjectTagging", "s3:PutObjectVersionTagging", "s3:GetObjectVersionTagging"]
        Resource = "${aws_s3_bucket.policy_files.arn}/*"
      },
      {
        Sid      = "AllowEnableS3EventBridgeEvents"
        Effect   = "Allow"
        Action   = ["s3:PutBucketNotification", "s3:GetBucketNotification"]
        Resource = aws_s3_bucket.policy_files.arn
      },
      {
        Sid      = "AllowPutValidationObject"
        Effect   = "Allow"
        Action   = "s3:PutObject"
        Resource = "${aws_s3_bucket.policy_files.arn}/malware-protection-resource-validation-object"
      },
      {
        Sid      = "AllowCheckBucketOwnership"
        Effect   = "Allow"
        Action   = "s3:ListBucket"
        Resource = aws_s3_bucket.policy_files.arn
      },
      {
        Sid      = "AllowMalwareScan"
        Effect   = "Allow"
        Action   = ["s3:GetObject", "s3:GetObjectVersion"]
        Resource = "${aws_s3_bucket.policy_files.arn}/*"
      },
      {
        Sid       = "AllowDecryptForMalwareScan"
        Effect    = "Allow"
        Action    = ["kms:GenerateDataKey", "kms:Decrypt"]
        Resource  = aws_kms_key.policy_files.arn
        Condition = { StringLike = { "kms:ViaService" = "s3.${var.region}.amazonaws.com" } }
      },
    ]
  })
}

resource "aws_guardduty_malware_protection_plan" "policy_files" {
  role = aws_iam_role.malware_protection.arn

  protected_resource {
    s3_bucket {
      bucket_name = aws_s3_bucket.policy_files.id
    }
  }

  actions {
    tagging {
      status = "ENABLED"
    }
  }

  depends_on = [aws_iam_role_policy.malware_protection]
}

# --- Hidden instructions: a guardrail with only the prompt-attack filter, applied to document text ---

resource "aws_bedrock_guardrail" "policy_files" {
  name                      = "${local.name}-policy-files"
  description               = "Detects prompt injection hidden in uploaded policy files"
  blocked_input_messaging   = "Hidden instructions found."
  blocked_outputs_messaging = "Hidden instructions found."

  content_policy_config {
    filters_config {
      type            = "PROMPT_ATTACK"
      input_strength  = "HIGH"
      output_strength = "NONE"
    }
  }
}

resource "aws_bedrock_guardrail_version" "policy_files" {
  guardrail_arn = aws_bedrock_guardrail.policy_files.guardrail_arn
  description   = "Prompt-attack filter, HIGH"
}

# --- Links: DNS Firewall answers domains on the AWS managed threat lists with a sentinel CNAME ---
# Workers resolve only a link's domain through the VPC resolver (never fetch it); the sentinel marks it unsafe.
# Applies to every service in the VPC, which also keeps them from reaching known threat domains.

resource "aws_route53_resolver_firewall_rule_group" "main" {
  name = local.name
}

resource "aws_route53_resolver_firewall_rule" "threats" {
  name                    = "aws-managed-aggregate-threats"
  firewall_rule_group_id  = aws_route53_resolver_firewall_rule_group.main.id
  firewall_domain_list_id = var.dns_firewall_threat_list_id
  priority                = 100
  action                  = "BLOCK"
  block_response          = "OVERRIDE"
  block_override_dns_type = "CNAME"
  block_override_domain   = local.blocked_domain_sentinel
  block_override_ttl      = 60
}

resource "aws_route53_resolver_firewall_rule_group_association" "main" {
  name                   = local.name
  firewall_rule_group_id = aws_route53_resolver_firewall_rule_group.main.id
  vpc_id                 = aws_vpc.main.id
  priority               = 101
}

locals {
  blocked_domain_sentinel = "blocked.compass.invalid"

  file_security_environment = {
    MALWARE_SCAN_ENABLED = "true"
    GUARDRAIL_ID         = aws_bedrock_guardrail.policy_files.guardrail_id
    GUARDRAIL_VERSION    = aws_bedrock_guardrail_version.policy_files.version
    DNS_FIREWALL_ENABLED = "true"
  }
}
