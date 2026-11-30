#!/usr/bin/env bash
# Runs terraform with the provider tokens and the alert email read from the repo-root .env, without printing them.
# Usage: scripts/tf.sh <terraform args...>   (run from infra/terraform, or pass -chdir=...)
set -euo pipefail

env_file="${ENV_FILE:-$(git rev-parse --show-toplevel)/.env}"

read_env() {
  # Last assignment wins; strips optional surrounding quotes. Never echoes the value.
  sed -n "s/^$1=//p" "$env_file" | tail -n 1 | sed -e 's/^"\(.*\)"$/\1/' -e "s/^'\(.*\)'$/\1/"
}

CLOUDFLARE_API_TOKEN="$(read_env CLOUDFLARE_API_TOKEN)"
TEMPORAL_CLOUD_API_KEY="$(read_env TEMPORAL_CLOUD_API_KEY)"
TF_VAR_alert_email="$(read_env ALERT_EMAIL)"
export CLOUDFLARE_API_TOKEN TEMPORAL_CLOUD_API_KEY TF_VAR_alert_email

exec terraform "$@"
