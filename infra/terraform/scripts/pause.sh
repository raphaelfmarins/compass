#!/usr/bin/env bash
# Stops or starts everything that bills by the hour, except the ALB and storage.
# Usage: scripts/pause.sh stop|start   (run from infra/terraform)
# RDS restarts by itself after 7 days stopped; run "stop" again if needed.
set -euo pipefail

region="${AWS_REGION:-us-east-1}"
here="$(cd "$(dirname "$0")" && pwd)"

case "${1:-}" in
  stop)
    "$here/tf.sh" apply -var running=false
    aws rds stop-db-instance --region "$region" --db-instance-identifier compass >/dev/null
    echo "Stopped: ECS services at 0, NAT instance and RDS stopped"
    ;;
  start)
    aws rds start-db-instance --region "$region" --db-instance-identifier compass >/dev/null || true
    aws rds wait db-instance-available --region "$region" --db-instance-identifier compass
    "$here/tf.sh" apply -var running=true
    echo "Started"
    ;;
  *)
    echo "Usage: $0 stop|start" >&2
    exit 1
    ;;
esac
