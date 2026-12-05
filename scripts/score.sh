#!/usr/bin/env bash
# Runs the official checker on the four documents that have answers.
set -euo pipefail
cd "$(dirname "$0")/.."
python3 tools/check.py --catalog catalog/field_catalog.json --answers answers --out out --docs documents "$@"
