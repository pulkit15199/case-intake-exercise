#!/usr/bin/env bash
# Rebuilds out/ from fixtures/, documents/ and the catalog — no key, no network.
# Usage: ./replay.sh [catalog-path]       (default: catalog/field_catalog.json)
#
# Builds the backend jar if sources are newer than the jar, then runs the
# pipeline in replay mode.  Exits 0 when every document succeeds, 1 otherwise.
# Works when called from any directory on Linux, macOS and Git Bash on Windows.
set -euo pipefail

REPO="$(cd "$(dirname "$0")" && pwd)"

# ---------------------------------------------------------------------------
# Resolve a path to an absolute POSIX path (no GNU realpath needed on macOS).
# ---------------------------------------------------------------------------
_abspath() {
    local p="$1"
    if [[ "$p" = /* ]]; then
        printf '%s' "$p"
    else
        printf '%s/%s' "$PWD" "$p"
    fi
}

# ---------------------------------------------------------------------------
# Convert to a Windows-native path when java.exe is a Win32 binary (Git Bash).
# On Linux/macOS this is a no-op.
# ---------------------------------------------------------------------------
_to_java_path() {
    if command -v cygpath >/dev/null 2>&1; then
        cygpath -w "$1"
    else
        printf '%s' "$1"
    fi
}

CATALOG="$(_abspath "${1:-$REPO/catalog/field_catalog.json}")"

# ---------------------------------------------------------------------------
# Build the backend jar — quiet, tests skipped, output to stderr so it
# does not mix with the pipeline's stdout summary.
# Maven skips automatically when nothing has changed, so this is fast on
# repeated runs.
# ---------------------------------------------------------------------------
"$REPO/backend/mvnw" \
    -q \
    -f "$REPO/backend/pom.xml" \
    package -DskipTests \
    >&2

# ---------------------------------------------------------------------------
# Locate the fat jar produced by spring-boot-maven-plugin.
# ---------------------------------------------------------------------------
JAR_GLOB=( "$REPO/backend/target/"case-intake-*-exec.jar )
JAR="${JAR_GLOB[0]}"
if [[ ! -f "$JAR" ]]; then
    echo "error: jar not found in $REPO/backend/target/" >&2
    exit 1
fi

# ---------------------------------------------------------------------------
# Convert all paths that Java will open to Windows-native format when needed.
# Spring Boot's SimpleCommandLineArgsParser requires --key=value (not --key value).
# ---------------------------------------------------------------------------
CATALOG_J="$(_to_java_path "$CATALOG")"
DOCS_J="$(_to_java_path "$REPO/documents")"
FIXTURES_J="$(_to_java_path "$REPO/fixtures")"
OUT_J="$(_to_java_path "$REPO/out")"
JAR_J="$(_to_java_path "$JAR")"

# ---------------------------------------------------------------------------
# Run the pipeline in replay mode.
#   -Dspring.main.banner-mode=off   no Spring Boot ASCII art
#   -Dlogging.level.root=WARN       suppress INFO startup lines; keep WARN/ERROR
#   exec                            replace the shell so java's exit code is
#                                   the script's exit code (0=all OK, 1=any fail)
# ---------------------------------------------------------------------------
exec java \
    -Dspring.main.banner-mode=off \
    -Dlogging.level.root=WARN \
    -Dcatalog.path="$CATALOG_J" \
    -jar "$JAR_J" \
    pipeline \
    "--mode=replay" \
    "--catalog=$CATALOG_J" \
    "--documents=$DOCS_J" \
    "--fixtures=$FIXTURES_J" \
    "--out=$OUT_J"
