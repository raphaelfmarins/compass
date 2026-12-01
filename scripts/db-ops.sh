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
# ECS caps container overrides at 8192 characters, so the SQL travels gzipped and base64-encoded.
sql_gz=$(cat scripts/demo/guard-begin.sql "$sql_file" scripts/demo/guard-end.sql | gzip -9 | base64 | tr -d '\n')
overrides=$(jq -n --arg sql "$sql_gz" '{containerOverrides: [{
  name: "db-ops",
  environment: [{name: "SQL_GZ", value: $sql}],
  command: ["bash", "-o", "pipefail", "-c",
    "printf %s \"$SQL_GZ\" | base64 -d | gunzip | psql -v ON_ERROR_STOP=1 --single-transaction -f -"]
}]}')
if [ "${#overrides}" -gt 8192 ]; then
  echo "The SQL is too large for an ECS override even compressed (${#overrides} > 8192 characters)." >&2
  exit 1
fi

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
