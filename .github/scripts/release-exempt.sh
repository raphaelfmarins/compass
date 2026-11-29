# shellcheck shell=bash
# Paths inside a component that neither need a version bump nor trigger a release. Sourced by
# check-versions.sh and changes.sh.
# shellcheck disable=SC2034
RELEASE_EXEMPT='\.md$|/src/test/|\.test\.tsx?$|^frontend/e2e/|^embeddings/tests/'
