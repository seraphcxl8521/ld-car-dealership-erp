#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SCHEMA="$ROOT/backend/erp-bootstrap/src/main/resources/db/init/common/V1__init_schema.sql"
SEED="$ROOT/backend/erp-bootstrap/src/main/resources/db/seed/demo/demo_seed.sql"
PARTS="$ROOT/backend/erp-bootstrap/src/main/resources/db/seed/demo/parts"
OUTPUT="$ROOT/backend/erp-bootstrap/src/main/resources/db/init/demo/V1__demo_init.sql"

if [ -d "$PARTS" ] && compgen -G "$PARTS/*.sql" > /dev/null; then
  cat "$PARTS"/*.sql > "$SEED"
fi

mkdir -p "$(dirname "$OUTPUT")"
{
  printf '%s\n\n' '-- Generated demo baseline: common schema plus demo seed. Do not edit manually.'
  cat "$SCHEMA"
  printf '\n'
  cat "$SEED"
} > "$OUTPUT"

echo "Generated $OUTPUT"
