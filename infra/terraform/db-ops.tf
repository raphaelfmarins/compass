# One-off database task (docs/deploy.md, Demo data): psql against the production database, started only by the Demo
# data workflow (.github/workflows/demo-data.yml) through scripts/db-ops.sh. No service; it runs in the workers' subnets
# and security group and reads only the database secret.

resource "aws_cloudwatch_log_group" "db_ops" {
  name              = "/ecs/${local.name}/db-ops"
  retention_in_days = 14
}

resource "aws_iam_role" "db_ops_execution" {
  name               = "${local.name}-db-ops-execution"
  assume_role_policy = data.aws_iam_policy_document.ecs_tasks_assume.json
}

resource "aws_iam_role_policy_attachment" "db_ops_execution" {
  role       = aws_iam_role.db_ops_execution.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonECSTaskExecutionRolePolicy"
}

resource "aws_iam_role_policy" "db_ops_secret" {
  name = "read-db-secret"
  role = aws_iam_role.db_ops_execution.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = "secretsmanager:GetSecretValue"
      Resource = aws_secretsmanager_secret.db.arn
    }]
  })
}

resource "aws_ecs_task_definition" "db_ops" {
  family                   = "${local.name}-db-ops"
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = 256
  memory                   = 512
  execution_role_arn       = aws_iam_role.db_ops_execution.arn

  runtime_platform {
    operating_system_family = "LINUX"
    cpu_architecture        = "ARM64"
  }

  container_definitions = jsonencode([{
    name = "db-ops"
    # Same image as the local database (docker-compose.yml): psql matching PostgreSQL 18.
    image     = "pgvector/pgvector:0.8.7-pg18"
    essential = true
    # scripts/db-ops.sh overrides the command with the SQL to run.
    command = ["psql", "-c", "SELECT 1"]
    environment = [
      { name = "PGHOST", value = aws_db_instance.main.address },
      { name = "PGDATABASE", value = aws_db_instance.main.db_name },
      { name = "PGSSLMODE", value = "require" },
    ]
    secrets = [
      { name = "PGUSER", valueFrom = "${aws_secretsmanager_secret.db.arn}:username::" },
      { name = "PGPASSWORD", valueFrom = "${aws_secretsmanager_secret.db.arn}:password::" },
    ]
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        awslogs-group         = aws_cloudwatch_log_group.db_ops.name
        awslogs-region        = var.region
        awslogs-stream-prefix = "db-ops"
      }
    }
  }])
}

# GitHub role of the Demo data workflow: trusted only in environment production (main only, see github.tf); may only
# start the db-ops task and read its result and logs.
resource "aws_iam_role" "github_db_ops" {
  name               = "${local.name}-github-db-ops"
  assume_role_policy = data.aws_iam_policy_document.github_environment["production"].json
}

resource "aws_iam_role_policy" "github_db_ops" {
  name = "run-db-ops"
  role = aws_iam_role.github_db_ops.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect    = "Allow"
        Action    = "ecs:RunTask"
        Resource  = "arn:aws:ecs:${var.region}:${data.aws_caller_identity.current.account_id}:task-definition/${aws_ecs_task_definition.db_ops.family}:*"
        Condition = { ArnEquals = { "ecs:cluster" = aws_ecs_cluster.main.arn } }
      },
      {
        Effect   = "Allow"
        Action   = "ecs:DescribeTasks"
        Resource = "arn:aws:ecs:${var.region}:${data.aws_caller_identity.current.account_id}:task/${aws_ecs_cluster.main.name}/*"
      },
      { Effect = "Allow", Action = "ecs:DescribeServices", Resource = aws_ecs_service.service["workers"].id },
      {
        Effect    = "Allow"
        Action    = "iam:PassRole"
        Resource  = aws_iam_role.db_ops_execution.arn
        Condition = { StringEquals = { "iam:PassedToService" = "ecs-tasks.amazonaws.com" } }
      },
      { Effect = "Allow", Action = "logs:GetLogEvents", Resource = "${aws_cloudwatch_log_group.db_ops.arn}:*" },
    ]
  })
}
