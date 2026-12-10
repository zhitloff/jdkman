#!/bin/sh
# Install jdkman with its bundled Java runtime.
#
# Usage:
#   ./scripts/install.sh                    build locally when a JDK 27 is
#                                           available, otherwise download the
#                                           latest published release
#   ./scripts/install.sh <archive>          install an already built
#                                           jdkman-<version>-dist.zip
#   ./scripts/install.sh --release [tag]    download a published release
#                                           (the latest when no tag is given)
#   ./scripts/install.sh --build            force a local build (needs JDK 27)
#
# Environment:
#   JDKMAN_INSTALL_DIR  install location (default ~/.local/lib/jdkman)
#   JDKMAN_BIN_DIR      launcher location (default ~/.local/bin)
#   JDKMAN_REPO         GitHub repository (default zhitloff/jdkman)
set -eu

REPO=${JDKMAN_REPO:-zhitloff/jdkman}
MODE=auto
ARCHIVE=
TAG=

usage() {
    cat <<'EOF'
Usage: install.sh [archive | --release [tag] | --build]

  (no arguments)      Build locally when a JDK 27 and a jdkman checkout are
                      present, otherwise download the latest release.
  <archive>           Install an already built jdkman-<version>-dist.zip or
                      jdkman-<version>-dist.tar.gz.
  --release [tag]     Download a published release (latest when no tag given).
  --build             Force a local build, which needs JDK 27.

The distribution carries its own Java runtime, so jdkman runs without any JDK.
Installing a published release needs neither Java nor a jdkman checkout.

Environment:
  JDKMAN_INSTALL_DIR  install location (default ~/.local/lib/jdkman)
  JDKMAN_BIN_DIR      launcher location (default ~/.local/bin)
  JDKMAN_REPO         GitHub repository (default zhitloff/jdkman)
EOF
}

while [ $# -gt 0 ]; do
    case $1 in
        -h | --help)
            usage
            exit 0
            ;;
        --release)
            MODE=release
            shift
            if [ $# -gt 0 ] && [ "${1#-}" = "$1" ]; then
                TAG=$1
                shift
            fi
            ;;
        --release=*)
            MODE=release
            TAG=${1#*=}
            shift
            ;;
        --build)
            MODE=build
            shift
            ;;
        -*)
            echo "jdkman: unknown option: $1" >&2
            usage >&2
            exit 2
            ;;
        *)
            if [ -n "$ARCHIVE" ]; then
                echo "jdkman: only one archive can be installed at a time" >&2
                exit 2
            fi
            ARCHIVE=$1
            shift
            ;;
    esac
done

if [ -n "$ARCHIVE" ] && [ "$MODE" != auto ]; then
    echo "jdkman: an archive cannot be combined with --release or --build" >&2
    exit 2
fi

TMP=$(mktemp -d "${TMPDIR:-/tmp}/jdkman-install.XXXXXX")
trap 'rm -rf "$TMP"' EXIT INT TERM

# When the script is piped into sh ($0 is not a file) there is no checkout.
if [ -f "${0:-}" ]; then
    SCRIPT_DIR=$(CDPATH= cd -P -- "$(dirname -- "$0")" && pwd)
    APP_ROOT=$(CDPATH= cd -P -- "$SCRIPT_DIR/.." 2>/dev/null && pwd || true)
else
    APP_ROOT=
fi

is_checkout() {
    [ -n "$APP_ROOT" ] && [ -x "$APP_ROOT/mvnw" ] && [ -f "$APP_ROOT/pom.xml" ]
}

java_feature() {
    "$1" -version 2>&1 | sed -n 's/.*version "\([0-9][0-9]*\).*/\1/p' | head -n 1
}

# Keep JAVA_HOME when it is a JDK 27, otherwise look for one managed by jdkman.
select_build_jdk() {
    if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ] \
            && [ "$(java_feature "$JAVA_HOME/bin/java")" = "27" ]; then
        return 0
    fi
    for candidate in "$HOME/.jdkman/jdks"/*/bin/java; do
        [ -x "$candidate" ] || continue
        if [ "$(java_feature "$candidate")" = "27" ]; then
            JAVA_HOME=$(CDPATH= cd -P -- "$(dirname -- "$(dirname -- "$candidate")")" && pwd)
            export JAVA_HOME
            return 0
        fi
    done
    return 1
}

build_distribution() {
    if ! is_checkout; then
        echo "jdkman: --build needs a jdkman checkout" >&2
        echo "  use --release to download a published release instead" >&2
        exit 1
    fi
    if ! select_build_jdk; then
        echo "jdkman: building the distribution needs JDK 27." >&2
        echo "  current JAVA_HOME: ${JAVA_HOME:-<unset>}" >&2
        echo "  install one with: jdkman jdk install 27" >&2
        echo "  or download a published release: ./scripts/install.sh --release" >&2
        exit 1
    fi
    echo "Building jdkman distribution..."
    if ! (cd "$APP_ROOT" && ./mvnw -q -Pdist -DskipTests verify >"$TMP/build.log" 2>&1); then
        echo "jdkman: building the distribution failed:" >&2
        tail -n 20 "$TMP/build.log" >&2
        exit 1
    fi
    ARCHIVE=$(ls -t "$APP_ROOT"/target/jdkman-*-dist.zip 2>/dev/null | head -1 || true)
    if [ -z "$ARCHIVE" ]; then
        echo "jdkman: distribution archive not found after the build" >&2
        exit 1
    fi
}

verify_checksum() {
    local_archive=$1
    checksum_file=$2
    expected=$(sed -n 's/^\([0-9a-fA-F]\{64\}\)[[:space:]].*/\1/p' "$checksum_file" | head -n 1)
    if [ -z "$expected" ]; then
        echo "jdkman: malformed checksum file: $checksum_file" >&2
        exit 1
    fi
    if command -v shasum >/dev/null 2>&1; then
        actual=$(shasum -a 256 "$local_archive" | awk '{print $1}')
    elif command -v sha256sum >/dev/null 2>&1; then
        actual=$(sha256sum "$local_archive" | awk '{print $1}')
    else
        echo "jdkman: warning: no sha256 tool found; skipping checksum verification" >&2
        return 0
    fi
    if [ "$actual" != "$expected" ]; then
        echo "jdkman: checksum mismatch for $local_archive" >&2
        echo "  expected $expected" >&2
        echo "  actual   $actual" >&2
        exit 1
    fi
    echo "Checksum verified."
}

download_release() {
    if ! command -v curl >/dev/null 2>&1; then
        echo "jdkman: curl is required to download a release" >&2
        exit 1
    fi

    tag=$TAG
    if [ "$tag" = "latest" ]; then
        tag=
    fi
    if [ -z "$tag" ]; then
        tag=$(curl -fsSL "https://api.github.com/repos/$REPO/releases/latest" \
                | sed -n 's/.*"tag_name"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' \
                | head -n 1 || true)
        if [ -z "$tag" ]; then
            echo "jdkman: cannot find the latest release of $REPO" >&2
            echo "  pass a tag (./scripts/install.sh --release v0.5.0) or a local archive" >&2
            exit 1
        fi
    fi

    version=${tag#v}
    if command -v unzip >/dev/null 2>&1; then
        filename="jdkman-$version-dist.zip"
    elif command -v tar >/dev/null 2>&1; then
        filename="jdkman-$version-dist.tar.gz"
    else
        echo "jdkman: unzip or tar is required to extract the distribution" >&2
        exit 1
    fi
    url="https://github.com/$REPO/releases/download/$tag/$filename"
    echo "Downloading jdkman $version from $REPO..."
    if ! curl -fL --retry 2 --connect-timeout 20 -o "$TMP/$filename" "$url"; then
        echo "jdkman: cannot download $url" >&2
        exit 1
    fi
    if curl -fsSL --connect-timeout 20 -o "$TMP/$filename.sha256" "$url.sha256" 2>/dev/null; then
        verify_checksum "$TMP/$filename" "$TMP/$filename.sha256"
    else
        echo "jdkman: warning: no checksum published for $tag" >&2
    fi
    ARCHIVE="$TMP/$filename"
}

case "$MODE" in
    release)
        download_release
        ;;
    build)
        build_distribution
        ;;
    auto)
        if [ -n "$ARCHIVE" ]; then
            :
        elif is_checkout && select_build_jdk; then
            build_distribution
        else
            if is_checkout; then
                echo "jdkman: no JDK 27 found; installing the latest published release" \
                        "instead (use --build to build locally)."
            fi
            download_release
        fi
        ;;
esac

if [ -z "$ARCHIVE" ] || [ ! -f "$ARCHIVE" ]; then
    echo "jdkman: distribution archive not found" >&2
    exit 1
fi

case "$ARCHIVE" in
    /*) ;;
    *) ARCHIVE="$(pwd)/$ARCHIVE" ;;
esac

ARCHIVE_NAME=${ARCHIVE##*/}
ARCHIVE_VERSION=${ARCHIVE_NAME#jdkman-}
case "$ARCHIVE_VERSION" in
    *-dist.zip) ARCHIVE_VERSION=${ARCHIVE_VERSION%-dist.zip} ;;
    *-dist.tar.gz) ARCHIVE_VERSION=${ARCHIVE_VERSION%-dist.tar.gz} ;;
    *) ARCHIVE_VERSION= ;;
esac
if [ -z "$ARCHIVE_VERSION" ]; then
    echo "jdkman: cannot read the version from $ARCHIVE_NAME" >&2
    exit 1
fi

INSTALL_DIR=${JDKMAN_INSTALL_DIR:-$HOME/.local/lib/jdkman}
BIN_DIR=${JDKMAN_BIN_DIR:-$HOME/.local/bin}

if [ -z "$INSTALL_DIR" ] || [ "$INSTALL_DIR" = "/" ] || [ "$INSTALL_DIR" = "$HOME" ]; then
    echo "jdkman: refusing to install into $INSTALL_DIR" >&2
    exit 1
fi

case "$ARCHIVE" in
    *.zip) unzip -q "$ARCHIVE" -d "$TMP" ;;
    *.tar.gz) tar -xzf "$ARCHIVE" -C "$TMP" ;;
    *)
        echo "jdkman: unsupported archive format: $ARCHIVE_NAME" >&2
        exit 1
        ;;
esac

SRC=$(find "$TMP" -mindepth 1 -maxdepth 1 -type d | head -1)
if [ -z "$SRC" ] || [ ! -x "$SRC/bin/jdkman" ]; then
    echo "jdkman: unexpected archive layout" >&2
    exit 1
fi

mkdir -p "$BIN_DIR" "$(dirname -- "$INSTALL_DIR")"
STAGE="$INSTALL_DIR.stage.$$"
rm -rf "$STAGE"
mkdir -p "$STAGE"
cp -R "$SRC/." "$STAGE/"
rm -rf "$INSTALL_DIR"
mv "$STAGE" "$INSTALL_DIR"
ln -sf "$INSTALL_DIR/bin/jdkman" "$BIN_DIR/jdkman"

REPORTED=$("$BIN_DIR/jdkman" --version 2>/dev/null || true)
case "$REPORTED" in
    *"$ARCHIVE_VERSION"*) ;;
    *)
        echo "jdkman: installed launcher reports '$REPORTED', expected" \
                "$ARCHIVE_VERSION from $ARCHIVE_NAME" >&2
        exit 1
        ;;
esac

echo "Installed jdkman $ARCHIVE_VERSION to $INSTALL_DIR"
echo "Launcher: $BIN_DIR/jdkman"
echo "$REPORTED"

case ":$PATH:" in
    *":$BIN_DIR:"*) ;;
    *)
        echo
        echo "Add $BIN_DIR to PATH, for example:"
        echo "  echo 'export PATH=\"$BIN_DIR:\$PATH\"' >> ~/.zshrc"
        ;;
esac
