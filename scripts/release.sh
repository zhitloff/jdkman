#!/bin/sh
# Publish a release: tag the current commit and push the tag. GitHub Actions
# builds the distribution and attaches it to the release, and
# 'scripts/install.sh --release' downloads it from there.
#
# Usage: ./scripts/release.sh
#
# The tag is v<project version> from pom.xml. Commit and push the sources first.
set -eu

APP_ROOT=$(CDPATH= cd -P -- "$(dirname -- "$0")/.." && pwd)
cd "$APP_ROOT"

VERSION=$(awk '
    /<artifactId>jdkman<\/artifactId>/ { project = 1; next }
    project && /<version>/ {
        gsub(/.*<version>[[:space:]]*/, "")
        gsub(/[[:space:]]*<\/version>.*/, "")
        print
        exit
    }
' pom.xml)

if [ -z "$VERSION" ]; then
    echo "release: cannot read the project version from pom.xml" >&2
    exit 1
fi

TAG="v$VERSION"

if ! git diff --quiet || ! git diff --cached --quiet; then
    echo "release: the working tree has uncommitted changes" >&2
    exit 1
fi

if git rev-parse -q --verify "refs/tags/$TAG" >/dev/null; then
    echo "release: tag $TAG already exists" >&2
    exit 1
fi

REMOTE=$(git remote get-url origin 2>/dev/null || true)
case "$REMOTE" in
    *github.com[:/]*) REPO=$(printf '%s' "$REMOTE" | sed -e 's|^.*github\.com[:/]||' -e 's|\.git$||') ;;
    *) REPO=zhitloff/jdkman ;;
esac

git tag -a "$TAG" -m "jdkman $TAG"
git push origin "$TAG"

echo "Pushed $TAG. GitHub Actions builds and publishes the distribution:"
echo "  https://github.com/$REPO/releases/tag/$TAG"
