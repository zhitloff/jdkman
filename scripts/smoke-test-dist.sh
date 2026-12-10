#!/bin/sh
# Run the bundled-runtime distribution without an external java.
set -eu

if [ $# -ne 1 ]; then
    echo "usage: $0 target/jdkman-<version>-dist.zip" >&2
    exit 2
fi

ARCHIVE=$1
if [ ! -f "$ARCHIVE" ]; then
    echo "jdkman: archive not found: $ARCHIVE" >&2
    exit 1
fi

TMP=$(mktemp -d "${TMPDIR:-/tmp}/jdkman-smoke.XXXXXX")
trap 'rm -rf "$TMP"' EXIT INT TERM

unzip -q "$ARCHIVE" -d "$TMP"
DIST=$(find "$TMP" -mindepth 1 -maxdepth 1 -type d | head -1)
if [ -z "$DIST" ] || [ ! -x "$DIST/bin/jdkman" ]; then
    echo "jdkman: unexpected archive layout" >&2
    exit 1
fi

# Empty environment: no JAVA_HOME, no java on PATH.
env -i HOME="$TMP/home" PATH=/usr/bin:/bin "$DIST/bin/jdkman" --version
env -i HOME="$TMP/home" PATH=/usr/bin:/bin "$DIST/bin/jdkman" \
    --jdkman.home="$TMP/home/.jdkman" jdk list
env -i HOME="$TMP/home" PATH=/usr/bin:/bin "$DIST/bin/jdkman" \
    --jdkman.home="$TMP/home/.jdkman" doctor >/dev/null

echo "Smoke test passed: bundled runtime works without external java."
