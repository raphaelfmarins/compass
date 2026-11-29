#!/usr/bin/env bash
# Stores the Anthropic API key in Secrets Manager (compass/anthropic-api-key, created by Terraform), read from
# ANTHROPIC_API_KEY or a hidden prompt. The key never reaches Terraform state, the terminal or a command line.
# Then apply with anthropic_api_key_set = true, so api and workers get it as ANTHROPIC_API_KEY.
set -euo pipefail

region="${AWS_REGION:-us-east-1}"
name="compass/anthropic-api-key"

key="${ANTHROPIC_API_KEY:-}"
if [[ -z "$key" ]]; then
  read -r -s -p "Anthropic API key: " key
  echo
fi
[[ -n "$key" ]] || { echo "No key given" >&2; exit 1; }

printf '%s' "$key" | aws secretsmanager put-secret-value --region "$region" --secret-id "$name" --secret-string file:///dev/stdin >/dev/null
echo "Anthropic API key stored in $name"
