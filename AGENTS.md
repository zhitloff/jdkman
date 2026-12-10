# AGENTS.md

## Project

`jdkman` is a Java 27 / Spring Boot 4 / Spring Shell 4 command-line manager for
JDK, Maven and Gradle versions. It exposes JDK, Maven and Gradle management
through Spring Shell commands; a TUI is not part of this project yet.

## Build and test

The build must run on JDK 27 (`maven.compiler.release=27`).

```sh
./mvnw test
./mvnw verify
```

Build the self-contained distribution with the bundled jlink runtime:

```sh
./mvnw -Pdist -DskipTests verify
./scripts/smoke-test-dist.sh target/jdkman-<version>-dist.zip
```

On Windows, build with `.\mvnw.cmd -Pdist -DskipTests verify` and smoke test the
archive with `.\scripts\smoke-test-dist.ps1 target\jdkman-<version>-dist.zip`.

Install it locally, either from a published release or from a local archive
(installing needs no JDK because the distribution carries its own runtime):

```sh
./scripts/install.sh --release
./scripts/install.sh target/jdkman-<version>-dist.zip
```

On Windows, install with PowerShell; it selects the `windows-x64` or
`windows-arm64` release archive and adds `%LOCALAPPDATA%\jdkman\bin` to the user
`PATH`:

```powershell
.\scripts\install.ps1
```

Smoke test the packaged application against a throwaway data directory:

```sh
java -jar target/jdkman-<version>.jar --jdkman.home=/tmp/jdkman-smoke jdk list
java -jar target/jdkman-<version>.jar --jdkman.home=/tmp/jdkman-smoke doctor
```

Interactive mode is started without arguments. Supplying a command disables it
automatically; only leading `--key=value` options reach Spring Boot.

## Code conventions

- Keep the layering: catalogs/fetch/install/env/store are framework-free
  services; `service.ManagerService` coordinates them; `shell` commands only
  parse arguments and format output.
- Do not add TUI dependencies. If a TUI is added later, reuse
  `ManagerService` rather than duplicating installation logic.
- New commands belong to a `@CommandGroup` with a short prefix
  (`jdk`, `tool`, `env`). Import annotations from
  `org.springframework.shell.core.command.annotation` (Spring Shell 4 package).
- JSON persistence uses `JsonFiles` with atomic writes; never write store files
  directly.
- Tests must not touch the real `~/.jdkman`; use a temporary or `target/`
  directory via `jdkman.home`.

## Versioning

Update the version in `pom.xml` when behaviour changes:

- patch (`x.y.z+1`) — fixes and small improvements;
- minor (`x.y+1.0`) — new functionality;
- major (`x+1.0.0`) — incompatible changes.

## Releases

`./scripts/release.sh` tags the current commit with `v<version>` and pushes the
tag; `.github/workflows/release.yml` builds the distribution for macOS (arm64,
x64), Linux (arm64, x64) and Windows (x64, arm64), smoke tests every archive and
publishes them with their `.sha256` checksums as GitHub release assets.
`scripts/install.sh` downloads the archive for the current platform on Unix and
`scripts/install.ps1` does the same on Windows, so committing and pushing the
sources first is required.
