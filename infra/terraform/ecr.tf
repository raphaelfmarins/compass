# One repository per image. Task definitions reference images by digest from the SSM parameters
# /compass/images/<repo>, written by the app pipelines after a stable deploy (scripts/deploy-service.sh), so an apply
# keeps the deployed image. scripts/push-images.sh seeds them on the first deploy. A repository with no parameter yet
# (a new component before its first pipeline run) gets the placeholder tag pending-first-deploy (docs/deploy.md).

locals {
  repositories = toset(["api", "web", "auth", "embeddings"])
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

data "aws_ssm_parameters_by_path" "images" {
  path = "/${local.name}/images"
}

locals {
  published_images = zipmap(
    [for name in data.aws_ssm_parameters_by_path.images.names : basename(name)],
    nonsensitive(data.aws_ssm_parameters_by_path.images.values),
  )
  images = {
    for repo in local.repositories :
    repo => lookup(local.published_images, repo, "${aws_ecr_repository.this[repo].repository_url}:pending-first-deploy")
  }
}
