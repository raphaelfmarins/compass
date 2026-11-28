# Original policy files: private, SSE-KMS, one prefix per company ({companyId}/policy-files/{fileId}).

resource "aws_s3_bucket" "policy_files" {
  bucket = "${local.name}-policy-files-${data.aws_caller_identity.current.account_id}"
}

# Customer managed key, so GuardDuty Malware Protection can be granted decrypt on it (file-security.tf).
# Objects written before the switch stay readable with the AWS managed key they were encrypted with.
resource "aws_kms_key" "policy_files" {
  description         = "Policy files bucket (${local.name})"
  enable_key_rotation = true
}

resource "aws_kms_alias" "policy_files" {
  name          = "alias/${local.name}-policy-files"
  target_key_id = aws_kms_key.policy_files.key_id
}

resource "aws_s3_bucket_server_side_encryption_configuration" "policy_files" {
  bucket = aws_s3_bucket.policy_files.id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm     = "aws:kms"
      kms_master_key_id = aws_kms_key.policy_files.arn
    }
    bucket_key_enabled = true
  }
}

resource "aws_s3_bucket_public_access_block" "policy_files" {
  bucket                  = aws_s3_bucket.policy_files.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_ownership_controls" "policy_files" {
  bucket = aws_s3_bucket.policy_files.id
  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

resource "aws_s3_bucket_versioning" "policy_files" {
  bucket = aws_s3_bucket.policy_files.id
  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_policy" "policy_files" {
  bucket = aws_s3_bucket.policy_files.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Sid       = "DenyInsecureTransport"
      Effect    = "Deny"
      Principal = "*"
      Action    = "s3:*"
      Resource  = [aws_s3_bucket.policy_files.arn, "${aws_s3_bucket.policy_files.arn}/*"]
      Condition = { Bool = { "aws:SecureTransport" = "false" } }
    }]
  })
}
