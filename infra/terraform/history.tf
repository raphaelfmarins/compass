# Manager situation history: encrypted per company with an envelope key. Each company's data key is generated and
# wrapped by this customer managed key with the encryption context company_id, so a wrapped key only unwraps for its
# own company. api and workers read HISTORY_KMS_KEY_ARN.

resource "aws_kms_key" "history" {
  description         = "Manager situation history, per-company data keys (${local.name})"
  enable_key_rotation = true
}

resource "aws_kms_alias" "history" {
  name          = "alias/${local.name}-history"
  target_key_id = aws_kms_key.history.key_id
}

data "aws_iam_policy_document" "history" {
  statement {
    actions   = ["kms:Encrypt", "kms:Decrypt", "kms:GenerateDataKey"]
    resources = [aws_kms_key.history.arn]
    condition {
      test     = "ForAllValues:StringEquals"
      variable = "kms:EncryptionContextKeys"
      values   = ["company_id"]
    }
    condition {
      test     = "Null"
      variable = "kms:EncryptionContext:company_id"
      values   = ["false"]
    }
  }
}

resource "aws_iam_role_policy" "history" {
  for_each = toset(["api", "workers"])
  name     = "history-key"
  role     = aws_iam_role.task[each.key].id
  policy   = data.aws_iam_policy_document.history.json
}
