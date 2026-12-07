#!/usr/bin/env bash
# Install: cp scripts/check-secrets.sh .git/hooks/pre-commit && chmod +x .git/hooks/pre-commit
# Blocks commits whose staged changes look like they contain an API key.
set -euo pipefail
PATTERN='(AIza[0-9A-Za-z_-]{30,}|sk-[A-Za-z0-9]{20,}|x-goog-api-key\s*[:=]\s*\S+|api[_-]?key["'"'"' :=]+[A-Za-z0-9_-]{16,}|LLM_API_KEY=[^ ]+)'
# Exclude this script itself from the scan to avoid self-detection of the pattern strings
DIFF=$(git diff --cached -U0 -- . ':(exclude)scripts/check-secrets.sh' ':(exclude)README.md')
if echo "$DIFF" | grep -E "^\+" | grep -v "^+++" | grep -i -E "$PATTERN" >/dev/null; then
  echo "BLOCKED: staged changes look like they contain an API key. Remove it and retry." >&2
  echo "$DIFF" | grep -E "^\+" | grep -v "^+++" | grep -i -E "$PATTERN" | sed 's/./*/30g' >&2
  exit 1
fi
