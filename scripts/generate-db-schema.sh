#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21}"
MVN="${MVN:-/opt/homebrew/bin/mvn}"
OUTPUT="$ROOT/docs/generated/db-schema.md"
COMMIT="$(git -C "$ROOT" rev-parse --short HEAD 2>/dev/null || printf 'unknown')"
if [ -n "$(git -C "$ROOT" status --porcelain 2>/dev/null || true)" ]; then
  WORKTREE="dirty"
else
  WORKTREE="clean"
fi

cd "$ROOT/backend"
JAVA_HOME="$JAVA_HOME" "$MVN" -q -pl erp-bootstrap -am \
  -Dtest=SchemaDocGenerator \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dschema.doc.path="$OUTPUT" \
  -Dschema.doc.commit="$COMMIT" \
  -Dschema.doc.worktree="$WORKTREE" \
  test

echo "Generated $OUTPUT"
