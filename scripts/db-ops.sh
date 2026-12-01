#!/usr/bin/env bash
# Runs one demo SQL file against the production database as a one-off ECS task (infra/terraform/db-ops.tf), in a single
# transaction between the demo guards (scripts/demo/guard-*.sql), and prints psql's output. Started by the Demo data
# workflow (.github/workflows/demo-data.yml) on a maintainer's request; see docs/deploy.md, Demo data.
# Usage: scripts/db-ops.sh scripts/demo/<file>.sql
set -euo pipefail

sql_file=${1:?usage: scripts/db-ops.sh <file.sql>}
cluster=compass
region=${AWS_REGION:-us-east-1}

network=$(aws ecs describe-services --region "$region" --cluster "$cluster" --services workers \
  --query 'services[0].networkConfiguration' --output json)
sql=$(cat scripts/demo/guard-begin.sql "$sql_file" scripts/demo/guard-end.sql)
overrides=$(jq -n --arg sql "$sql" \
  '{containerOverrides: [{name: "db-ops", command: ["psql", "-v", "ON_ERROR_STOP=1", "--single-transaction", "-c", $sql]}]}')

task_arn=$(aws ecs run-task --region "$region" --cluster "$cluster" --launch-type FARGATE \
  --task-definition compass-db-ops --network-configuration "$network" --overrides "$overrides" \
  --query 'tasks[0].taskArn' --output text)
echo "Started $task_arn; waiting for it to stop..."
aws ecs wait tasks-stopped --region "$region" --cluster "$cluster" --tasks "$task_arn"

aws logs get-log-events --region "$region" --log-group-name /ecs/compass/db-ops \
  --log-stream-name "db-ops/db-ops/${task_arn##*/}" --query 'events[].message' --output text | tr '\t' '\n'
exit_code=$(aws ecs describe-tasks --region "$region" --cluster "$cluster" --tasks "$task_arn" \
  --query 'tasks[0].containers[0].exitCode' --output text)
echo "psql exit code: $exit_code"
[ "$exit_code" = "0" ]
