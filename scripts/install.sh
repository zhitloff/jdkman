#!/bin/sh
# Install jdkman with its bundled Java runtime.
#
# Usage:
#   ./scripts/install.sh [path/to/jdkman-<version>-dist.zip]
#
# Without an archive argument the distribution is built first. The install
# directory and bin directory can be overridden with JDKMAN_INSTALL_DIR and
# JDKMAN_BIN_DIR.
set -eu

APP_ROOT=$(CDPATH= cd -P -- "$(dirname -- "$0")/.." && pwd)
ARCHIVE=${1:-}

if [ -z "$ARCHIVE" ]; then
    echo "Building jdkman distribution..."
    (cd "$APP_ROOT" && ./mvnw -q -Pdist -DskipTests verify)
    ARCHIVE=$(ls -t "$APP_ROOT"/target/jdkman-*-dist.zip 2>/dev/null | head -1 || true)
fi

if [ -z "$ARCHIVE" ] || [ ! -f "$ARCHIVE" ]; then
    echo "jdkman: distribution archive not found" >&2
    exit 1
fi

case "$ARCHIVE" in
    /*) ;;
    *) ARCHIVE="$(pwd)/$ARCHIVE" ;;
esac

INSTALL_DIR=${JDKMAN_INSTALL_DIR:-$HOME/.local/lib/jdkman}
BIN_DIR=${JDKMAN_BIN_DIR:-$HOME/.local/bin}

if [ -z "$INSTALL_DIR" ] || [ "$INSTALL_DIR" = "/" ] || [ "$INSTALL_DIR" = "$HOME" ]; then
    echo "jdkman: refusing to install into $INSTALL_DIR" >&2
    exit 1
fi

TMP=$(mktemp -d "${TMPDIR:-/tmp}/jdkman-install.XXXXXX")
trap 'rm -rf "$TMP"' EXIT INT TERM

unzip -q "$ARCHIVE" -d "$TMP"
SRC=$(find "$TMP" -mindepth 1 -maxdepth 1 -type d | head -1)
if [ -z "$SRC" ] || [ ! -x "$SRC/bin/jdkman" ]; then
    echo "jdkman: unexpected archive layout" >&2
    exit 1
fi

mkdir -p "$BIN_DIR"
rm -rf "$INSTALL_DIR"
mkdir -p "$INSTALL_DIR"
cp -R "$SRC/." "$INSTALL_DIR/"
ln -sf "$INSTALL_DIR/bin/jdkman" "$BIN_DIR/jdkman"

echo "Installed jdkman to $INSTALL_DIR"
echo "Launcher: $BIN_DIR/jdkman"
"$BIN_DIR/jdkman" --version

case ":$PATH:" in
    *":$BIN_DIR:"*) ;;
    *)
        echo
        echo "Add $BIN_DIR to PATH, for example:"
        echo "  echo 'export PATH=\"$BIN_DIR:\$PATH\"' >> ~/.zshrc"
        ;;
esac
