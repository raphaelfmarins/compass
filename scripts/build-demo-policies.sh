#!/usr/bin/env bash
# Copies the synthetic Varanda policies (evals/fixtures/varanda/policies, the source of truth) into
# docs/demo-policies/case-varanda as .txt files, a format the Admin "Add files" upload accepts. Superseded versions
# are left out.
set -euo pipefail
cd "$(dirname "$0")/.."
src=evals/fixtures/varanda/policies
out=docs/demo-policies/case-varanda
mkdir -p "$out"
rm -f "$out"/*.txt
for file in "$src"/*.md; do
  name="$(basename "$file" .md)"
  [[ "$name" == *-superseded ]] || cp "$file" "$out/$name.txt"
done
