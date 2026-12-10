#!/usr/bin/env sh
# Thin wrapper around the Maven wrapper so every build uses the project JDK 27.
set -e
cd "$(dirname "$0")/.."
exec ./mvnw "$@"
