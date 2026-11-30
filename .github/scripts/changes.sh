#!/usr/bin/env bash
# Decides which CI jobs run (docs/deploy.md). Prints for $GITHUB_OUTPUT:
# - tests:   components to test; a change to the pipeline itself tests everything.
# - deploys: components to release (not on pull requests); Markdown- or test-only changes do not release.
# - evals:   true when a push changes the prompts, the answer pipeline code, the eval runner or cases, the model
#            (infra/terraform/variables.tf) or evals.yml.
# Env: EVENT (github.event_name), BASE_REF (pull requests), BEFORE (pushes).
set -euo pipefail
source "$(dirname "$0")/release-exempt.sh"

case "$EVENT" in
  workflow_dispatch) # manual infra run (allow_destroy)
    echo 'tests=[]'
    echo 'deploys=["infra"]'
    echo 'evals=false'
    exit 0 ;;
  pull_request) files="$(git diff --name-only "origin/$BASE_REF...HEAD")" ;;
  *)
    if git cat-file -e "$BEFORE^{commit}" 2> /dev/null; then
      files="$(git diff --name-only "$BEFORE" HEAD)"
    else
      files="$(git ls-files)" # unknown previous commit: treat everything as changed
    fi ;;
esac

released="$(grep -v -E "$RELEASE_EXEMPT" <<< "$files" || true)"
touches() { grep -q -E "$1" <<< "$2"; }
pipeline() { touches '^\.github/(workflows|scripts)/' "$files"; }

tests=()
deploys=()
for pair in backend:backend frontend:web auth:auth embeddings:embeddings; do
  dir="${pair%%:*}" component="${pair#*:}"
  if touches "^$dir/" "$files" || pipeline; then tests+=("$dir"); fi
  if touches "^$dir/" "$released"; then deploys+=("$component"); fi
done
if [[ ${#tests[@]} -gt 0 ]] || touches '^(docker-compose\.yml|\.env\.example)$' "$files"; then tests+=(stack); fi
if touches '^infra/terraform/' "$files" || pipeline; then tests+=(infra); fi
if touches '^infra/terraform/' "$files"; then deploys+=(infra); fi
answer_pipeline='/(assist|situation)/|/(Assist[^/]*|ChatModel[^/]*|HttpEmbeddings|RuleIndex[^/]*|ReplyTranslator)\.kt$'
evals=false
if touches "^backend/src/main/resources/prompts/|^backend/src/main/kotlin/.*($answer_pipeline)|^backend/src/test/kotlin/.*/eval/|^evals/|^infra/terraform/variables\.tf$|^\.github/workflows/evals\.yml$" "$files"; then
  evals=true
fi
[[ "$EVENT" == pull_request ]] && deploys=() evals=false

json() { if [[ $# -eq 0 ]]; then echo '[]'; else printf '%s\n' "$@" | jq -R . | jq -cs .; fi; }
echo "tests=$(json ${tests[@]+"${tests[@]}"})"
echo "deploys=$(json ${deploys[@]+"${deploys[@]}"})"
echo "evals=$evals"
