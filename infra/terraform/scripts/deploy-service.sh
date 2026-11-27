#!/usr/bin/env bash
# Rolls ECS services onto the image digests published in SSM (/compass/images/<repo>), keeping the rest of
# the Terraform-managed task definition. Terraform reads the same parameters, so later applies agree.
# Usage: scripts/deploy-service.sh <service> [service ...]   (services: web auth api workers)
set -euo pipefail

region="${AWS_REGION:-us-east-1}"
cluster="compass"

for service in "$@"; do
  repo="$service"
  [[ "$service" == "workers" ]] && repo="api"
  image="$(aws ssm get-parameter --region "$region" --name "/compass/images/$repo" --query Parameter.Value --output text)"
  definition="$(aws ecs describe-task-definition --region "$region" --task-definition "compass-$service" --query taskDefinition)"
  input="$(jq --arg image "$image" '.containerDefinitions[0].image = $image
    | del(.taskDefinitionArn, .revision, .status, .requiresAttributes, .compatibilities, .registeredAt, .registeredBy)' <<< "$definition")"
  arn="$(aws ecs register-task-definition --region "$region" --cli-input-json "$input" \
    --query taskDefinition.taskDefinitionArn --output text)"
  aws ecs update-service --region "$region" --cluster "$cluster" --service "$service" --task-definition "$arn" >/dev/null
  echo "$service -> $arn"
done
