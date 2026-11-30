# ECS Fargate on Graviton: web and auth behind the ALB, api private (Service Connect, reached by web only),
# workers (api image, worker profile) with no inbound traffic, embeddings private (Service Connect, reached by api
# and workers only). Each service scales between 1 task and its max_tasks (autoscaling.tf).
# Logs go to CloudWatch for now; the self-hosted LGTM stack comes in a later step.

locals {
  cognito_issuer = "https://cognito-idp.${var.region}.amazonaws.com/${aws_cognito_user_pool.main.id}"

  backend_environment = {
    AWS_REGION          = var.region
    DATABASE_URL        = "jdbc:postgresql://${aws_db_instance.main.address}:5432/${aws_db_instance.main.db_name}"
    S3_BUCKET           = aws_s3_bucket.policy_files.bucket
    TEMPORAL_ADDRESS    = temporalcloud_namespace.compass.endpoints.grpc_address
    TEMPORAL_NAMESPACE  = temporalcloud_namespace.compass.id
    JWT_ISSUER_URI      = local.cognito_issuer
    JWT_JWK_SET_URI     = "${local.cognito_issuer}/.well-known/jwks.json"
    DIRECTORY_PROVIDER  = "configured"
    EMBEDDINGS_URL      = "http://embeddings:8090"
    HISTORY_KMS_KEY_ARN = aws_kms_key.history.arn
    # Model for rule extraction and answers; the prompt files hold the preferred one.
    RULE_EXTRACTION_MODEL = var.bedrock_inference_profile
    ASSIST_MODEL          = var.bedrock_inference_profile
  }

  backend_secrets = merge(
    {
      POSTGRES_USER     = "${aws_secretsmanager_secret.db.arn}:username::"
      POSTGRES_PASSWORD = "${aws_secretsmanager_secret.db.arn}:password::"
      TEMPORAL_API_KEY  = aws_secretsmanager_secret.temporal_api_key.arn
    },
    # A task fails to start on a secret without a value, so the key is injected only once it is set.
    var.anthropic_api_key_set ? { ANTHROPIC_API_KEY = aws_secretsmanager_secret.anthropic_api_key.arn } : {},
  )

  node_health   = "fetch('http://localhost:%d%s').then(r => process.exit(r.ok ? 0 : 1), () => process.exit(1))"
  python_health = "import urllib.request; urllib.request.urlopen('http://localhost:%d%s')"

  services = {
    web = {
      image     = local.images.web
      cpu       = 512
      memory    = 1024
      max_tasks = 4
      port      = 3000
      health    = "/health"
      environment = {
        API_BASE_URL     = "http://api:8080/api"
        AUTH_COOKIE_NAME = "compass_access_token"
        AUTH_URL         = "https://${var.auth_host}"
      }
      secrets = {}
    }
    auth = {
      image     = local.images.auth
      cpu       = 256
      memory    = 512
      max_tasks = 2
      port      = 3001
      health    = "/sign-in"
      environment = {
        AUTH_MODE                   = "cognito"
        AUTH_URL                    = "https://${var.auth_host}"
        AUTH_COOKIE_NAME            = "compass_access_token"
        AUTH_COOKIE_DOMAIN          = ".${var.zone_name}"
        AUTH_ALLOWED_ORIGINS        = "https://${var.web_host}"
        AUTH_REFRESH_TOKEN_TTL_DAYS = "7"
        AUTH_COGNITO_ID             = aws_cognito_user_pool_client.auth.id
        AUTH_COGNITO_ISSUER         = local.cognito_issuer
        AUTH_COGNITO_DOMAIN         = "https://${aws_cognito_user_pool_domain.main.domain}.auth.${var.region}.amazoncognito.com"
        AUTH_FEDERATED_DOMAINS      = var.federated_domains
      }
      secrets = {
        AUTH_SECRET         = aws_secretsmanager_secret.auth_secret.arn
        AUTH_COGNITO_SECRET = aws_secretsmanager_secret.cognito_client_secret.arn
      }
    }
    api = {
      image       = local.images.api
      cpu         = 1024
      memory      = 2048
      max_tasks   = 4
      port        = 8080
      health      = null
      environment = local.backend_environment
      secrets     = local.backend_secrets
    }
    workers = {
      image       = local.images.api
      cpu         = 512
      memory      = 1024
      max_tasks   = 3
      port        = null
      health      = null
      environment = merge(local.backend_environment, local.file_security_environment, { SPRING_PROFILES_ACTIVE = "worker" })
      secrets     = local.backend_secrets
    }
    # voyage-4-nano (~340M parameters, ~1.4 GB in float32) on CPU, baked into the image.
    embeddings = {
      image       = local.images.embeddings
      cpu         = 1024
      memory      = 3072
      max_tasks   = 3
      port        = 8090
      health      = "/health"
      environment = {}
      secrets     = {}
    }
  }

  public_services = toset(["web", "auth"])
  python_services = toset(["embeddings"]) # health check with the image's Python instead of Node
  exec_services   = toset(["web", "api"]) # ECS Exec for diagnostics (web reaches api over Service Connect)

  # The Service Connect proxy ends a request after 15 s by default, which cut streamed replies and indexing calls.
  # Seconds, above the callers' own limits: replies stream for up to 2 minutes, document embeddings wait up to 60 s.
  service_connect_request_timeouts = { api = 150, embeddings = 90 }
}

resource "aws_ecs_cluster" "main" {
  name = local.name

  setting {
    name  = "containerInsights"
    value = "disabled"
  }

  service_connect_defaults {
    namespace = aws_service_discovery_http_namespace.main.arn
  }
}

resource "aws_ecs_cluster_capacity_providers" "main" {
  cluster_name       = aws_ecs_cluster.main.name
  capacity_providers = ["FARGATE"]
}

resource "aws_service_discovery_http_namespace" "main" {
  name = local.name
}

resource "aws_cloudwatch_log_group" "service" {
  for_each          = local.services
  name              = "/ecs/${local.name}/${each.key}"
  retention_in_days = 14
}

# --- Security groups ---

resource "aws_security_group" "service" {
  for_each    = local.services
  name        = "${local.name}-${each.key}"
  description = "ECS service ${each.key}"
  vpc_id      = aws_vpc.main.id
}

resource "aws_vpc_security_group_ingress_rule" "from_alb" {
  for_each                     = local.public_services
  security_group_id            = aws_security_group.service[each.key].id
  referenced_security_group_id = aws_security_group.alb.id
  ip_protocol                  = "tcp"
  from_port                    = local.services[each.key].port
  to_port                      = local.services[each.key].port
  description                  = "From the ALB"
}

resource "aws_vpc_security_group_ingress_rule" "api_from_web" {
  security_group_id            = aws_security_group.service["api"].id
  referenced_security_group_id = aws_security_group.service["web"].id
  ip_protocol                  = "tcp"
  from_port                    = 8080
  to_port                      = 8080
  description                  = "From web over Service Connect"
}

resource "aws_vpc_security_group_ingress_rule" "embeddings_from_backend" {
  for_each                     = toset(["api", "workers"])
  security_group_id            = aws_security_group.service["embeddings"].id
  referenced_security_group_id = aws_security_group.service[each.key].id
  ip_protocol                  = "tcp"
  from_port                    = 8090
  to_port                      = 8090
  description                  = "From ${each.key} over Service Connect"
}

resource "aws_vpc_security_group_egress_rule" "backend_to_embeddings" {
  for_each                     = toset(["api", "workers"])
  security_group_id            = aws_security_group.service[each.key].id
  referenced_security_group_id = aws_security_group.service["embeddings"].id
  ip_protocol                  = "tcp"
  from_port                    = 8090
  to_port                      = 8090
  description                  = "To embeddings over Service Connect"
}

resource "aws_vpc_security_group_egress_rule" "https" {
  for_each          = local.services
  security_group_id = aws_security_group.service[each.key].id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
  description       = "HTTPS to AWS APIs, Cognito and ECR"
}

resource "aws_vpc_security_group_egress_rule" "web_to_api" {
  security_group_id            = aws_security_group.service["web"].id
  referenced_security_group_id = aws_security_group.service["api"].id
  ip_protocol                  = "tcp"
  from_port                    = 8080
  to_port                      = 8080
  description                  = "To api over Service Connect"
}

resource "aws_vpc_security_group_egress_rule" "backend_to_db" {
  for_each                     = toset(["api", "workers"])
  security_group_id            = aws_security_group.service[each.key].id
  referenced_security_group_id = aws_security_group.db.id
  ip_protocol                  = "tcp"
  from_port                    = 5432
  to_port                      = 5432
  description                  = "To PostgreSQL"
}

resource "aws_vpc_security_group_egress_rule" "backend_to_temporal" {
  for_each          = toset(["api", "workers"])
  security_group_id = aws_security_group.service[each.key].id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 7233
  to_port           = 7233
  description       = "To Temporal Cloud (gRPC)"
}

# --- IAM ---

data "aws_iam_policy_document" "ecs_tasks_assume" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ecs-tasks.amazonaws.com"]
    }
    condition {
      test     = "ArnLike"
      variable = "aws:SourceArn"
      values   = ["arn:aws:ecs:${var.region}:${data.aws_caller_identity.current.account_id}:*"]
    }
  }
}

# Execution roles: pull images, write logs, read only the service's own secrets.
resource "aws_iam_role" "execution" {
  for_each           = local.services
  name               = "${local.name}-${each.key}-execution"
  assume_role_policy = data.aws_iam_policy_document.ecs_tasks_assume.json
}

resource "aws_iam_role_policy_attachment" "execution" {
  for_each   = local.services
  role       = aws_iam_role.execution[each.key].name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonECSTaskExecutionRolePolicy"
}

resource "aws_iam_role_policy" "execution_secrets" {
  for_each = { for name, service in local.services : name => service if length(service.secrets) > 0 }
  name     = "read-own-secrets"
  role     = aws_iam_role.execution[each.key].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect = "Allow"
      Action = "secretsmanager:GetSecretValue"
      # valueFrom may select a JSON key (arn:...:secret:name:key::); the policy needs the secret ARN.
      Resource = distinct([for value in values(each.value.secrets) : join(":", slice(split(":", value), 0, 7))])
    }]
  })
}

# Task roles: what the application itself may call.
resource "aws_iam_role" "task" {
  for_each           = local.services
  name               = "${local.name}-${each.key}-task"
  assume_role_policy = data.aws_iam_policy_document.ecs_tasks_assume.json
}

data "aws_iam_policy_document" "policy_files" {
  statement {
    actions   = ["s3:GetObject", "s3:PutObject", "s3:DeleteObject"]
    resources = ["${aws_s3_bucket.policy_files.arn}/*"]
  }
  statement {
    actions   = ["s3:ListBucket"]
    resources = [aws_s3_bucket.policy_files.arn]
  }
  statement {
    actions   = ["kms:Decrypt", "kms:GenerateDataKey"]
    resources = [aws_kms_key.policy_files.arn]
  }
}

resource "aws_iam_role_policy" "policy_files" {
  for_each = toset(["api", "workers"])
  name     = "policy-files"
  role     = aws_iam_role.task[each.key].id
  policy   = data.aws_iam_policy_document.policy_files.json
}

# Workers read the GuardDuty scan tag, purge every version of a file with malware, and apply the guardrail.
resource "aws_iam_role_policy" "file_security" {
  name = "file-security"
  role = aws_iam_role.task["workers"].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = ["s3:GetObjectTagging", "s3:DeleteObjectVersion"]
        Resource = "${aws_s3_bucket.policy_files.arn}/*"
      },
      {
        Effect   = "Allow"
        Action   = "s3:ListBucketVersions"
        Resource = aws_s3_bucket.policy_files.arn
      },
      {
        Effect   = "Allow"
        Action   = "bedrock:ApplyGuardrail"
        Resource = aws_bedrock_guardrail.policy_files.guardrail_arn
      },
    ]
  })
}

data "aws_bedrock_inference_profile" "answer" {
  inference_profile_id = var.bedrock_inference_profile
}

# Invoking the inference profile only: the profile and the models it routes to. Also used by the evals role (github.tf).
locals {
  bedrock_invoke_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["bedrock:InvokeModel", "bedrock:InvokeModelWithResponseStream"]
      Resource = concat([data.aws_bedrock_inference_profile.answer.inference_profile_arn], data.aws_bedrock_inference_profile.answer.models[*].model_arn)
    }]
  })
}

# Workers extract rules; the api composes manager answers.
resource "aws_iam_role_policy" "bedrock" {
  for_each = toset(["api", "workers"])
  name     = "bedrock-invoke"
  role     = aws_iam_role.task[each.key].id
  policy   = local.bedrock_invoke_policy
}

moved {
  from = aws_iam_role_policy.bedrock
  to   = aws_iam_role_policy.bedrock["workers"]
}

resource "aws_iam_role_policy" "exec" {
  for_each = local.exec_services
  name     = "ecs-exec"
  role     = aws_iam_role.task[each.key].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["ssmmessages:CreateControlChannel", "ssmmessages:CreateDataChannel", "ssmmessages:OpenControlChannel", "ssmmessages:OpenDataChannel"]
      Resource = "*"
    }]
  })
}

# --- Task definitions and services ---

resource "aws_ecs_task_definition" "service" {
  for_each                 = local.services
  family                   = "${local.name}-${each.key}"
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = each.value.cpu
  memory                   = each.value.memory
  execution_role_arn       = aws_iam_role.execution[each.key].arn
  task_role_arn            = aws_iam_role.task[each.key].arn

  runtime_platform {
    operating_system_family = "LINUX"
    cpu_architecture        = "ARM64"
  }

  container_definitions = jsonencode([merge(
    {
      name                   = each.key
      image                  = each.value.image
      essential              = true
      readonlyRootFilesystem = false
      # ECS overrides the image's HOSTNAME with the task hostname; Next.js must keep listening on all interfaces.
      environment  = [for name, value in merge(each.value.environment, contains(local.public_services, each.key) ? { HOSTNAME = "0.0.0.0" } : {}) : { name = name, value = value }]
      secrets      = [for name, arn in each.value.secrets : { name = name, valueFrom = arn }]
      portMappings = each.value.port == null ? [] : [{ name = "http", containerPort = each.value.port, protocol = "tcp", appProtocol = "http" }]
      logConfiguration = {
        logDriver = "awslogs"
        options = {
          awslogs-group         = aws_cloudwatch_log_group.service[each.key].name
          awslogs-region        = var.region
          awslogs-stream-prefix = each.key
        }
      }
    },
    # Distroless images have no shell or curl: probe with the image's own Node (or Python) runtime.
    each.value.health == null ? {} : {
      healthCheck = {
        command = contains(local.python_services, each.key) ? (
          ["CMD", "python", "-c", format(local.python_health, each.value.port, each.value.health)]
          ) : (
          ["CMD", "/nodejs/bin/node", "-e", format(local.node_health, each.value.port, each.value.health)]
        )
        interval    = 15
        timeout     = 5
        retries     = 3
        startPeriod = contains(local.python_services, each.key) ? 120 : 30
      }
    }
  )])
}

resource "aws_ecs_service" "service" {
  for_each               = local.services
  name                   = each.key
  cluster                = aws_ecs_cluster.main.id
  task_definition        = aws_ecs_task_definition.service[each.key].arn
  desired_count          = var.running ? 1 : 0 # at creation only; Application Auto Scaling owns it afterwards
  launch_type            = "FARGATE"
  enable_execute_command = contains(local.exec_services, each.key)
  propagate_tags         = "SERVICE"

  health_check_grace_period_seconds = contains(local.public_services, each.key) ? 60 : null

  network_configuration {
    subnets          = aws_subnet.private[*].id
    security_groups  = [aws_security_group.service[each.key].id]
    assign_public_ip = false
  }

  deployment_circuit_breaker {
    enable   = true
    rollback = true
  }

  dynamic "load_balancer" {
    for_each = contains(local.public_services, each.key) ? [each.key] : []
    content {
      target_group_arn = aws_lb_target_group.service[each.key].arn
      container_name   = each.key
      container_port   = each.value.port
    }
  }

  # Servers: api (for web) and embeddings (for api and workers). web and workers are clients; auth needs none.
  dynamic "service_connect_configuration" {
    for_each = contains(["web", "api", "workers", "embeddings"], each.key) ? [each.key] : []
    content {
      enabled   = true
      namespace = aws_service_discovery_http_namespace.main.arn

      dynamic "service" {
        for_each = contains(["api", "embeddings"], each.key) ? [each.key] : []
        content {
          port_name      = "http"
          discovery_name = each.key
          client_alias {
            port     = each.value.port
            dns_name = each.key
          }
          timeout {
            per_request_timeout_seconds = local.service_connect_request_timeouts[each.key]
          }
        }
      }
    }
  }

  lifecycle {
    ignore_changes = [desired_count]
  }

  depends_on = [aws_lb_listener.https]
}
