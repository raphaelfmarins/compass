#!/usr/bin/env bash
# Builds the arm64 images, pushes them to ECR (immutable tags) and publishes each digest to the SSM
# parameter /compass/images/<repo>, which Terraform and scripts/deploy-service.sh read.
# Usage: scripts/push-images.sh [api|web|auth|embeddings ...]   (default: all)
set -euo pipefail

region="${AWS_REGION:-us-east-1}"
root="$(git rev-parse --show-toplevel)"
account="$(aws sts get-caller-identity --query Account --output text)"
registry="$account.dkr.ecr.$region.amazonaws.com"
tag="${IMAGE_TAG:-$(git rev-parse --short=12 HEAD)}"
if [[ -z "${IMAGE_TAG:-}" && -n "$(git status --porcelain)" ]]; then tag="$tag-dirty-$(date +%s)"; fi

context_of() {
  case "$1" in
    api) echo backend ;;
    web) echo frontend ;;
    auth) echo auth ;;
    embeddings) echo embeddings ;;
    *) echo "Unknown repository: $1" >&2; exit 1 ;;
  esac
}

if [[ $# -eq 0 ]]; then set -- api web auth embeddings; fi

aws ecr get-login-password --region "$region" | docker login --username AWS --password-stdin "$registry" >/dev/null

digest_of() {
  aws ecr describe-images --region "$region" --repository-name "compass/$1" --image-ids "imageTag=$tag" \
    --query 'imageDetails[0].imageDigest' --output text 2>/dev/null
}

for repo in "$@"; do
  uri="$registry/compass/$repo"
  if ! digest="$(digest_of "$repo")"; then
    docker build --platform linux/arm64 -t "$uri:$tag" "$root/$(context_of "$repo")"
    docker push "$uri:$tag" >/dev/null
    digest="$(digest_of "$repo")"
  fi
  aws ssm put-parameter --region "$region" --name "/compass/images/$repo" --type String --overwrite \
    --value "$uri@$digest" >/dev/null
  echo "$repo -> $uri@$digest"
done
