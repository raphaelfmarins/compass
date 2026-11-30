#!/usr/bin/env bash
# Fails when a component changed against the base ref but its manifest version did not.
# Changes only to Markdown or tests do not need a bump. Usage: check-versions.sh <base-ref>, e.g. origin/main.
set -euo pipefail
source "$(dirname "$0")/release-exempt.sh"

base="$1"
status=0

version_of() { # <ref-or-worktree> <component>
  local ref="$1" component="$2" manifest
  case "$component" in
    backend) manifest="backend/build.gradle.kts" ;;
    embeddings) manifest="embeddings/pyproject.toml" ;;
    *) manifest="$component/package.json" ;;
  esac
  local content
  if [ "$ref" = "HEAD" ]; then content="$(cat "$manifest")"; else content="$(git show "$ref:$manifest" 2>/dev/null)" || return 0; fi
  if [ "$component" = "backend" ] || [ "$component" = "embeddings" ]; then
    sed -n 's/^version = "\(.*\)"$/\1/p' <<<"$content"
  else
    jq -r .version <<<"$content"
  fi
}

for component in backend frontend auth embeddings; do
  paths=("$component")
  [ "$component" = backend ] && paths+=(config/customers) # packaged into the backend image
  changed="$(git diff --name-only "$base...HEAD" -- "${paths[@]}" \
    | grep -v -E "$RELEASE_EXEMPT" || true)"
  [ -z "$changed" ] && continue

  before="$(version_of "$base" "$component")"
  after="$(version_of HEAD "$component")"
  if [ -n "$before" ] && [ "$before" = "$after" ]; then
    echo "::error::$component changed but its version is still $after; bump it in its manifest (docs/deploy.md)."
    status=1
  else
    echo "$component: ${before:-new} -> $after"
  fi
done

exit "$status"
