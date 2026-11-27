# One repository per image. Deploys reference images by digest, published by scripts/push-images.sh
# (or .github/workflows/deploy.yml) to the SSM parameters /compass/images/<repo>.

locals {
  repositories = toset(["api", "web", "auth"])
}

resource "aws_ecr_repository" "this" {
  for_each             = local.repositories
  name                 = "${local.name}/${each.key}"
  image_tag_mutability = "IMMUTABLE"

  image_scanning_configuration {
    scan_on_push = true
  }
}

resource "aws_ecr_lifecycle_policy" "this" {
  for_each   = aws_ecr_repository.this
  repository = each.value.name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "Keep the last 20 images"
      selection    = { tagStatus = "any", countType = "imageCountMoreThan", countNumber = 20 }
      action       = { type = "expire" }
    }]
  })
}

data "aws_ssm_parameter" "image" {
  for_each = local.repositories
  name     = "/${local.name}/images/${each.key}"
}

locals {
  images = { for repo, parameter in data.aws_ssm_parameter.image : repo => nonsensitive(parameter.value) }
}
