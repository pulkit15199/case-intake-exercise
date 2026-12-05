#!/usr/bin/env bash
# Rebuilds out/ from fixtures/, documents/ and the catalog. No key, no network.
# Usage: ./replay.sh [catalog-path]     (default: catalog/field_catalog.json)
# TODO: adapt the argument names to your Runner once it exists.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
CATALOG="$(realpath "${1:-$ROOT/catalog/field_catalog.json}")"
"$ROOT/backend/mvnw" -q -f "$ROOT/backend/pom.xml" spring-boot:run \
  -Dspring-boot.run.arguments="pipeline --mode=replay --catalog=$CATALOG --documents=$ROOT/documents --fixtures=$ROOT/fixtures --out=$ROOT/out"
