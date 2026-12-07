#!/usr/bin/env bash
# Starts the full review stack locally: Spring API (port 8080) + Vite (port 5173).
#
# • No API key required — the API serves the committed out/ and fixtures/.
# • Builds the backend jar if the target/ jar is missing.
# • Installs frontend Node modules if node_modules/ is missing.
# • Ctrl-C stops both servers cleanly.
#
# Requirements: Java 21+ and Node 18+ on PATH.
# Usage:  ./start.sh
#         ./start.sh --api-only    (skip the Vite dev server)

set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

# Warn when sourced — set -e in a sourced script exits the parent shell on error.
if [[ "${BASH_SOURCE[0]}" != "${0}" ]]; then
  echo "warning: run this script with 'bash start.sh' or './start.sh', not 'source start.sh'" >&2
fi
API_PORT=8080
VITE_PORT=5173
API_ONLY=false
[[ "${1:-}" == "--api-only" ]] && API_ONLY=true

# ── Helpers ──────────────────────────────────────────────────────────────────

_info()  { printf '\033[0;36m→\033[0m  %s\n' "$*" >&2; }
_ok()    { printf '\033[0;32m✓\033[0m  %s\n' "$*" >&2; }
_err()   { printf '\033[0;31merror:\033[0m %s\n' "$*" >&2; exit 1; }

# Convert a POSIX path to a Windows path when java.exe is a Win32 binary (Git Bash).
_to_java_path() {
  if command -v cygpath >/dev/null 2>&1; then
    cygpath -w "$1"
  else
    printf '%s' "$1"
  fi
}

# ── Java version check ────────────────────────────────────────────────────────

_check_java() {
  command -v java >/dev/null 2>&1 || _err "java not found in PATH. Install JDK 21+."
  local raw
  raw=$(java -version 2>&1 | head -1)
  # Version string is either: java version "21.0.x" or openjdk version "21.0.x"
  local major
  major=$(printf '%s' "$raw" | grep -oE '"[0-9]+' | head -1 | tr -d '"')
  if [[ -z "$major" ]] || [[ "$major" -lt 21 ]]; then
    _err "Java 21+ required; found: $raw"
  fi
  _ok "Java $major detected"
}

# ── Build backend jar if absent ───────────────────────────────────────────────

_ensure_jar() {
  local jar_glob=( "$REPO/backend/target/"case-intake-*.jar )
  local jar="${jar_glob[0]:-}"
  if [[ ! -f "$jar" ]]; then
    _info "Building backend jar (this takes about 30 s the first time)…"
    "$REPO/backend/mvnw" -q -f "$REPO/backend/pom.xml" package -DskipTests >&2
    jar_glob=( "$REPO/backend/target/"case-intake-*.jar )
    jar="${jar_glob[0]:-}"
    [[ -f "$jar" ]] || _err "Build succeeded but jar not found in backend/target/"
    _ok "Backend jar built"
  else
    _ok "Backend jar found ($(basename "$jar"))"
  fi
  printf '%s' "$jar"
}

# ── Start API server ──────────────────────────────────────────────────────────

_start_api() {
  local jar="$1"
  local catalog_j docs_j out_j jar_j
  catalog_j="$(_to_java_path "$REPO/catalog/field_catalog.json")"
  docs_j="$(_to_java_path "$REPO/documents")"
  out_j="$(_to_java_path "$REPO/out")"
  jar_j="$(_to_java_path "$jar")"

  _info "Starting API server on http://localhost:${API_PORT} …"
  java \
    -Dspring.main.banner-mode=off \
    -Dlogging.level.root=WARN \
    -Dcatalog.path="$catalog_j" \
    -Dapi.documents-path="$docs_j" \
    -Dapi.out-path="$out_j" \
    -jar "$jar_j" \
    &
  API_PID=$!

  # Wait up to 15 s for the API to respond
  local waited=0
  while ! curl -sf "http://localhost:${API_PORT}/api/catalog" >/dev/null 2>&1; do
    sleep 1
    (( waited++ )) || true
    if [[ $waited -ge 15 ]]; then
      _err "API did not start within 15 s. Check the log above for errors."
    fi
  done
  _ok "API ready at http://localhost:${API_PORT}"
}

# ── Install frontend deps if needed ──────────────────────────────────────────

_ensure_frontend() {
  if [[ ! -d "$REPO/frontend/node_modules" ]]; then
    _info "Installing frontend dependencies (npm install)…"
    npm install --prefix "$REPO/frontend" >&2
    _ok "Frontend dependencies installed"
  else
    _ok "Frontend node_modules present"
  fi
}

# ── Cleanup on exit ───────────────────────────────────────────────────────────

API_PID=""
_cleanup() {
  if [[ -n "$API_PID" ]]; then
    kill "$API_PID" 2>/dev/null && _info "API server stopped" || true
  fi
}
trap _cleanup INT TERM EXIT

# ── Main ──────────────────────────────────────────────────────────────────────

echo >&2
echo "  Case Intake Review — local dev stack" >&2
echo "  ─────────────────────────────────────" >&2
echo >&2

_check_java
JAR=$(_ensure_jar)
_start_api "$JAR"

if $API_ONLY; then
  _ok "Running API only (--api-only). Press Ctrl-C to stop."
  wait "$API_PID"
  exit 0
fi

_ensure_frontend

echo >&2
printf '\033[0;32m✓\033[0m  Open \033[1mhttp://localhost:%s\033[0m in your browser\n' "$VITE_PORT" >&2
echo >&2

# Run Vite in the foreground; cleanup trap will kill the API when it exits.
npm run dev --prefix "$REPO/frontend"
