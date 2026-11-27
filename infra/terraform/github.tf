# GitHub Actions roles (OIDC, no AWS keys in GitHub). The account's GitHub OIDC provider already exists.
# - deploy: app pipelines (deploy-backend/web/auth.yml) push images and roll ECS services onto them.
# - plan:   infra.yml plan job (environment infra-plan, also on pull requests): read-only.
# - infra:  infra.yml apply job: applies the reviewed saved plan.
# deploy and infra both run in environment production, which only main can use (see docs/deploy.md).

data "aws_iam_openid_connect_provider" "github" {
  url = "https://token.actions.githubusercontent.com"
}

locals {
  state_bucket_arn = "arn:aws:s3:::compass-tfstate-${data.aws_caller_identity.current.account_id}"
}

data "aws_iam_policy_document" "github_assume" {
  for_each = { production = "production", plan = "infra-plan" }

  statement {
    actions = ["sts:AssumeRoleWithWebIdentity"]
    principals {
      type        = "Federated"
      identifiers = [data.aws_iam_openid_connect_provider.github.arn]
    }
    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:aud"
      values   = ["sts.amazonaws.com"]
    }
    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:sub"
      values   = ["repo:${var.github_repository}:environment:${each.value}"]
    }
  }
}

resource "aws_iam_role" "github_deploy" {
  name               = "${local.name}-github-deploy"
  assume_role_policy = data.aws_iam_policy_document.github_assume["production"].json
}

resource "aws_iam_role_policy" "github_deploy" {
  name = "deploy"
  role = aws_iam_role.github_deploy.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = "ecr:GetAuthorizationToken", Resource = "*" },
      {
        Effect = "Allow"
        Action = [
          "ecr:BatchCheckLayerAvailability", "ecr:BatchGetImage", "ecr:CompleteLayerUpload", "ecr:DescribeImages",
          "ecr:GetDownloadUrlForLayer", "ecr:InitiateLayerUpload", "ecr:PutImage", "ecr:UploadLayerPart",
        ]
        Resource = [for repository in aws_ecr_repository.this : repository.arn]
      },
      {
        # The deployed image digest, which Terraform reads so an apply keeps it (ecr.tf).
        Effect   = "Allow"
        Action   = ["ssm:GetParameter", "ssm:PutParameter"]
        Resource = "arn:aws:ssm:${var.region}:${data.aws_caller_identity.current.account_id}:parameter/${local.name}/images/*"
      },
      # RegisterTaskDefinition and DescribeTaskDefinition do not support resource-level permissions.
      { Effect = "Allow", Action = ["ecs:DescribeTaskDefinition", "ecs:RegisterTaskDefinition"], Resource = "*" },
      {
        Effect   = "Allow"
        Action   = ["ecs:DescribeServices", "ecs:UpdateService"]
        Resource = [for service in aws_ecs_service.service : service.id]
      },
      {
        Effect    = "Allow"
        Action    = "iam:PassRole"
        Resource  = concat([for role in aws_iam_role.execution : role.arn], [for role in aws_iam_role.task : role.arn])
        Condition = { StringEquals = { "iam:PassedToService" = "ecs-tasks.amazonaws.com" } }
      },
    ]
  })
}

# Plan: read everything Terraform refreshes, plus the two secrets read at plan time; no object reads in the policy
# files bucket. Plans run with -lock=false; the saved plan goes to the state bucket (plans/) for the apply job.
resource "aws_iam_role" "github_plan" {
  name               = "${local.name}-github-plan"
  assume_role_policy = data.aws_iam_policy_document.github_assume["plan"].json
}

resource "aws_iam_role_policy_attachment" "github_plan" {
  role       = aws_iam_role.github_plan.name
  policy_arn = "arn:aws:iam::aws:policy/ReadOnlyAccess"
}

resource "aws_iam_role_policy" "github_plan" {
  name = "plan"
  role = aws_iam_role.github_plan.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = "secretsmanager:GetSecretValue"
        Resource = [aws_secretsmanager_secret.db.arn, data.aws_secretsmanager_secret_version.google_oauth.secret_arn]
      },
      { Effect = "Allow", Action = "s3:PutObject", Resource = "${local.state_bucket_arn}/plans/*" },
      { Effect = "Deny", Action = "s3:GetObject*", Resource = "${aws_s3_bucket.policy_files.arn}/*" },
    ]
  })
}

# Infra: applies any reviewed plan, so it needs broad rights: PowerUserAccess plus IAM for the compass roles.
resource "aws_iam_role" "github_infra" {
  name               = "${local.name}-github-infra"
  assume_role_policy = data.aws_iam_policy_document.github_assume["production"].json
}

resource "aws_iam_role_policy_attachment" "github_infra" {
  role       = aws_iam_role.github_infra.name
  policy_arn = "arn:aws:iam::aws:policy/PowerUserAccess"
}

resource "aws_iam_role_policy" "github_infra" {
  name = "terraform"
  role = aws_iam_role.github_infra.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["iam:Get*", "iam:List*"], Resource = "*" },
      {
        Effect   = "Allow"
        Action   = "iam:*"
        Resource = "arn:aws:iam::${data.aws_caller_identity.current.account_id}:role/${local.name}-*"
      },
    ]
  })
}
