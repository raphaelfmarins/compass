# GitHub Actions roles (OIDC, no AWS keys in GitHub). The account's GitHub OIDC provider already exists.
# - deploy: the deploy jobs of ci.yml and rollback.yml push images and roll ECS services onto them.
# - infra:  the infra-apply job of ci.yml plans and applies Terraform.
# - evals:  the evals job of ci.yml calls the Bedrock inference profile to run the eval golden cases (evals/README.md).
# - db-ops: the Demo data workflow starts the one-off database task (db-ops.tf).
# Deploy and infra trust only jobs in environment production, evals only jobs in environment evals; both environments
# accept only main, so no pull request job can assume any of them, and the evals job cannot assume a production role
# (see docs/deploy.md).

data "aws_iam_openid_connect_provider" "github" {
  url = "https://token.actions.githubusercontent.com"
}

data "aws_iam_policy_document" "github_environment" {
  for_each = toset(["production", "evals"])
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
      values   = ["${var.github_oidc_subject_prefix}:environment:${each.key}"]
    }
  }
}

resource "aws_iam_role" "github_deploy" {
  name               = "${local.name}-github-deploy"
  assume_role_policy = data.aws_iam_policy_document.github_environment["production"].json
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

resource "aws_iam_role" "github_evals" {
  name               = "${local.name}-github-evals"
  assume_role_policy = data.aws_iam_policy_document.github_environment["evals"].json
}

resource "aws_iam_role_policy" "github_evals" {
  name   = "bedrock-invoke"
  role   = aws_iam_role.github_evals.id
  policy = local.bedrock_invoke_policy
}

# Infra: applies any plan, so it needs broad rights: PowerUserAccess plus IAM for the compass roles.
resource "aws_iam_role" "github_infra" {
  name               = "${local.name}-github-infra"
  assume_role_policy = data.aws_iam_policy_document.github_environment["production"].json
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
