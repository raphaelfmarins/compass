# PostgreSQL 18 with pgvector (the extension is created by the api's first Flyway migration).
# The master password is generated into Secrets Manager (compass/db) and set write-only, so it never
# reaches Terraform state. Not RDS-managed: its automatic rotation would break running tasks.

resource "aws_db_subnet_group" "main" {
  name       = local.name
  subnet_ids = aws_subnet.private[*].id
}

resource "aws_security_group" "db" {
  name        = "${local.name}-db"
  description = "PostgreSQL: api and workers only"
  vpc_id      = aws_vpc.main.id
}

resource "aws_vpc_security_group_ingress_rule" "db_from_backend" {
  for_each                     = { api = aws_security_group.service["api"].id, workers = aws_security_group.service["workers"].id }
  security_group_id            = aws_security_group.db.id
  referenced_security_group_id = each.value
  ip_protocol                  = "tcp"
  from_port                    = 5432
  to_port                      = 5432
  description                  = "From ${each.key}"
}

resource "aws_db_instance" "main" {
  identifier                 = local.name
  engine                     = "postgres"
  engine_version             = "18.7"
  instance_class             = "db.t4g.small"
  allocated_storage          = 20
  max_allocated_storage      = 100 # storage autoscaling: RDS grows the volume when free space runs low
  storage_type               = "gp3"
  storage_encrypted          = true
  db_name                    = "compass"
  username                   = "compass"
  password_wo                = jsondecode(ephemeral.aws_secretsmanager_secret_version.db.secret_string).password
  password_wo_version        = 1
  db_subnet_group_name       = aws_db_subnet_group.main.name
  vpc_security_group_ids     = [aws_security_group.db.id]
  multi_az                   = false
  publicly_accessible        = false
  backup_retention_period    = 7
  auto_minor_version_upgrade = true
  deletion_protection        = true
  skip_final_snapshot        = false
  final_snapshot_identifier  = "${local.name}-final"
  copy_tags_to_snapshot      = true

  lifecycle {
    ignore_changes = [engine_version] # minor upgrades are applied by RDS
  }
}
