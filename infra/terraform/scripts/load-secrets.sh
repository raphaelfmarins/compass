#!/usr/bin/env bash
# Copies the Google OAuth client from the repo-root .env into Secrets Manager (compass/google-oauth).
# Values go to the AWS CLI on stdin, never on the command line or the terminal.
set -euo pipefail

env_file="${ENV_FILE:-$(git rev-parse --show-toplevel)/.env}"
region="${AWS_REGION:-us-east-1}"
name="compass/google-oauth"

read_env() {
  sed -n "s/^$1=//p" "$env_file" | tail -n 1 | sed -e 's/^"\(.*\)"$/\1/' -e "s/^'\(.*\)'$/\1/"
}

payload="$(GOOGLE_CLIENT_ID="$(read_env GOOGLE_CLIENT_ID)" GOOGLE_CLIENT_SECRET="$(read_env GOOGLE_CLIENT_SECRET)" \
  python3 -c 'import json, os; print(json.dumps({"client_id": os.environ["GOOGLE_CLIENT_ID"], "client_secret": os.environ["GOOGLE_CLIENT_SECRET"]}))')"

if aws secretsmanager describe-secret --region "$region" --secret-id "$name" >/dev/null 2>&1; then
  printf '%s' "$payload" | aws secretsmanager put-secret-value --region "$region" --secret-id "$name" --secret-string file:///dev/stdin >/dev/null
else
  printf '%s' "$payload" | aws secretsmanager create-secret --region "$region" --name "$name" \
    --description "Google OAuth client for Cognito federation" --secret-string file:///dev/stdin >/dev/null
fi
echo "Stored $name"
