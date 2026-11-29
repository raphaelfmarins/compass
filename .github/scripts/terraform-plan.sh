#!/usr/bin/env bash
# Runs terraform plan in the current directory with the given extra arguments, logs the full output to stderr
# and prints a Markdown summary (changed addresses and totals only, never values). Fails when the plan fails.
set -euo pipefail

terraform plan -input=false -no-color "$@" 2>&1 | tee plan.txt >&2
echo '### Terraform plan'
echo '```'
grep -E '^  # .+ (will|must) be|^Plan:|^No changes' plan.txt || true
echo '```'
