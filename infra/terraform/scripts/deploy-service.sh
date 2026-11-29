#!/usr/bin/env bash
# Rolls ECS services onto one image, keeping the rest of each service's current (Terraform-shaped) task definition.
# Waits until every service is stable on the new revision (the circuit breaker rolls back a failed deployment, which
# fails this script), then publishes the image to SSM (/compass/images/<repo>) so a later Terraform apply keeps it.
# Usage: scripts/deploy-service.sh <registry>/compass/<repo>@sha256:... <service> [service ...]   (web auth api workers embeddings)
set -euo pipefail

region="${AWS_REGION:-us-east-1}"
cluster="compass"
image="$1"
shift
repo="${image##*/compass/}"
repo="${repo%%[@:]*}"

revisions=()
for service in "$@"; do
  current="$(aws ecs describe-services --region "$region" --cluster "$cluster" --services "$service" \
    --query 'services[0].taskDefinition' --output text)"
  definition="$(aws ecs describe-task-definition --region "$region" --task-definition "$current" --query taskDefinition)"
  input="$(jq --arg image "$image" '.containerDefinitions[0].image = $image
    | del(.taskDefinitionArn, .revision, .status, .requiresAttributes, .compatibilities, .registeredAt, .registeredBy)' <<< "$definition")"
  revision="$(aws ecs register-task-definition --region "$region" --cli-input-json "$input" \
    --query taskDefinition.taskDefinitionArn --output text)"
  aws ecs update-service --region "$region" --cluster "$cluster" --service "$service" --task-definition "$revision" >/dev/null
  revisions+=("$revision")
  echo "$service -> $revision"
done

aws ecs wait services-stable --region "$region" --cluster "$cluster" --services "$@"

services=("$@")
for i in "${!services[@]}"; do
  service="${services[$i]}"
  running="$(aws ecs describe-services --region "$region" --cluster "$cluster" --services "$service" \
    --query 'services[0].taskDefinition' --output text)"
  if [[ "$running" != "${revisions[$i]}" ]]; then
    echo "$service rolled back to $running" >&2
    exit 1
  fi
done

aws ssm put-parameter --region "$region" --name "/compass/images/$repo" --type String --overwrite --value "$image" >/dev/null
echo "Stable on $image"
