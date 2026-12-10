# jdkman

**English** | [Русский](README.ru.md)

Command-line manager for JDK, Maven and Gradle versions. It provides catalog
handling, downloaders, installers, stores and environment management, exposed
through Spring Shell commands.

- Java 27
- Spring Boot 4.2
- Spring Shell 4

The TUI is intentionally not part of this project yet.

## Build

```sh
./mvnw verify
```

The build requires JDK 27 (`maven.compiler.release=27`). The Maven wrapper
downloads Maven 3.9 on first use.

Run the tests only:

```sh
./mvnw test
```

## Install with a bundled Java runtime

The published distribution carries its own trimmed Java runtime, so installing
and running jdkman needs no JDK at all. On macOS and Linux with `curl`:

```sh
curl -fsSL https://raw.githubusercontent.com/zhitloff/jdkman/master/scripts/install.sh | sh
```

This downloads the latest release for this machine (macOS or Linux, arm64 or
x64), verifies its SHA-256 checksum and installs it to `~/.local/lib/jdkman`
with the launcher `~/.local/bin/jdkman`. Each release ships a separate archive
per platform because the bundled runtime is native to it.

On Windows, run the PowerShell installer instead:

```powershell
$installer = Join-Path $env:TEMP 'install-jdkman.ps1'
Invoke-WebRequest https://raw.githubusercontent.com/zhitloff/jdkman/master/scripts/install.ps1 -OutFile $installer
& $installer
```

It selects the `windows-x64` or `windows-arm64` archive, installs jdkman to
`%LOCALAPPDATA%\jdkman`, adds its `bin` directory to the user `PATH` and needs
no JDK. The same script accepts `-Release v0.6.0`, `-Archive
path\to\jdkman-0.6.0-dist.zip` and `-Build` from a checkout.

From a checkout:

```sh
./scripts/install.sh                  # build locally when JDK 27 is available,
                                      # otherwise the latest published release
./scripts/install.sh --release        # always the latest published release
./scripts/install.sh --release v0.6.0 # a specific release
./scripts/install.sh --build          # force a local build (needs JDK 27)
./scripts/install.sh target/jdkman-0.6.0-dist.zip
```

Building needs JDK 27; the script uses `JAVA_HOME` when it is a JDK 27 and
otherwise a JDK 27 installed under `~/.jdkman/jdks`. The archives are produced at
`target/jdkman-<version>-dist.zip` and `.tar.gz` and contain:

```
jdkman-<version>/
├── jdkman.jar
├── runtime/        jlink Java runtime (java.base, java.net.http, ...)
└── bin/
    ├── jdkman
    └── jdkman.bat
```

Release archives include the platform in their name
(`jdkman-<version>-<platform>-dist.zip`); `scripts/install.sh` and
`scripts/install.ps1` pick the one for the current machine.

Override the install locations with `JDKMAN_INSTALL_DIR` and `JDKMAN_BIN_DIR`.

Smoke test an archive without relying on an external `java`:

```sh
./scripts/smoke-test-dist.sh target/jdkman-0.6.0-dist.zip
```

### Publish a release

Push the sources, then tag the version from `pom.xml`; GitHub Actions builds the
distribution for macOS (arm64, x64), Linux (arm64, x64) and Windows (x64,
arm64), checks the tag against `pom.xml`, smoke tests every archive and attaches
them with their `.sha256` checksums:

```sh
git push origin master
./scripts/release.sh
```

## Run

Interactive shell:

```sh
./mvnw spring-boot:run
# or, after packaging:
java -jar target/jdkman-0.6.0.jar
```

One command and exit (interactive mode is disabled automatically when a
command is supplied):

```sh
java -jar target/jdkman-0.6.0.jar jdk list
java -jar target/jdkman-0.6.0.jar jdk search 21
java -jar target/jdkman-0.6.0.jar env status
java -jar target/jdkman-0.6.0.jar doctor
```

`--version` and `--help` work before Spring starts:

```sh
java -jar target/jdkman-0.6.0.jar --version
java -jar target/jdkman-0.6.0.jar --help
```

Leading `--key=value` options are passed to Spring Boot, for example:

```sh
java -jar target/jdkman-0.6.0.jar --jdkman.home=/tmp/jdkman-home jdk list
```

## Commands

Start jdkman from a terminal with the `jdkman` command (after installing the
distribution) or `java -jar target/jdkman-0.6.0.jar` when running the built
archive. Without arguments it opens the interactive shell: the shell prints
the `shell:>` prompt and waits for the commands listed below.

```text
$ jdkman
shell:> jdk list
shell:> jdk search 21
shell:> quit
```

Commands are typed one at a time at the `shell:>` prompt and run immediately
(the prompt comes back). `help` lists every command, `quit` or `exit` closes
the shell. A command can also be passed on the launch line —
`jdkman jdk list` — and then jdkman runs it and exits without the prompt.

### JDK

| Command | Description |
| --- | --- |
| `jdk list` | List installed JDKs; `*` marks the default |
| `jdk search [query] [--distro v\|all] [--ea] [--all] [--refresh] [--limit n]` | Search available builds |
| `jdk install <spec> [--ea] [--force]` | Install a JDK |
| `jdk default <id>` / `jdk default --clear` | Set or clear the global default |
| `jdk uninstall <id>` | Delete an installed JDK |
| `jdk distros [--refresh]` | List known distributions |

`<spec>` accepts `21`, `temurin-21`, `temurin@21`, `zulu@25`, a full version
such as `temurin-21.0.5+11`, and `--ea` allows early-access builds.

Without `--distro` the search uses the default distribution (`temurin`), while
`--distro all` queries every vendor from `vendors.json` at once:

```text
shell:> jdk search --distro all --limit 200
shell:> jdk search zulu@25
```

When a vendor cannot be reached through either its own feed or Foojay (for
example after the GitHub API rate limit is hit and Foojay is down) its name is
listed after the table as `Not searched: ...`, details go to
`~/.jdkman/logs/jdkman.log`, and the other vendors are listed as usual.

### Maven and Gradle

| Command | Description |
| --- | --- |
| `tool list [maven\|gradle\|all]` | List installed versions |
| `tool available <maven\|gradle> [--limit n]` | List catalog versions |
| `tool install <maven\|gradle> <version> [--force]` | Install a version |
| `tool default <maven\|gradle> <version>` | Set the global default |
| `tool unset <maven\|gradle>` | Clear the global default |
| `tool uninstall <maven\|gradle> <version>` | Delete a version |

### Environment and diagnostics

| Command | Description |
| --- | --- |
| `env status` | Show the current JDK/Maven/Gradle links and `JAVA_HOME` |
| `env activate [--shell sh\|powershell\|cmd]` | Write the activate script and print how to source it |
| `env init [--shell ...] [--profile path]` | Install a block into the shell profile |
| `env uninstall [--shell ...] [--profile path]` | Remove the block from the shell profile |
| `env scripts` | Regenerate `env.sh`, `env.ps1` and `env.cmd` |
| `doctor [-v]` | Diagnose the installation and environment |

Example first run:

```sh
jdk search 21
jdk install temurin-21
jdk default temurin-21.0.13.1+2
env init
env activate
source ~/.jdkman/activate.sh
```

## Where the builds come from

jdkman only downloads official builds; nothing is mirrored or rebuilt locally.
Catalogs are queried live and kept in memory for 10 minutes (the distribution
list is also persisted in `~/.jdkman/cache`); downloaded archives are verified
against the checksum the source publishes, when it publishes one.

### JDK

With the default provider `auto`, a known distribution is routed to its own
API and everything else goes to Foojay:

| Distribution | Source |
| --- | --- |
| `temurin` (default) | Adoptium API, `https://api.adoptium.net` |
| `zulu` | Azul Metadata API, `https://api.azul.com/metadata/v1` |
| `corretto` | Amazon Corretto download host, `https://corretto.aws` |
| `microsoft` | Microsoft OpenJDK links, `https://aka.ms` |
| `sap_machine` | GitHub releases, `SAP/SapMachine` |
| `semeru` | GitHub releases, `ibmruntimes/semeru<major>-binaries` |
| `graalvm` | GitHub releases, `graalvm/graalvm-ce-builds` |
| `liberica` | GitHub releases, `bell-sw/Liberica` |
| `dragonwell` | GitHub releases, `dragonwell-project/dragonwell<major>` |
| `kona` | GitHub releases, `Tencent/TencentKona-<major>` |
| any other | Foojay Disco v3 API, `https://api.foojay.io/disco/v3.0` |

The routing is configurable: `JDKMAN_JDK_PROVIDER=adoptium` uses only the
Adoptium (Temurin) catalog, `JDKMAN_JDK_PROVIDER=foojay` sends every lookup to
Foojay. Vendors are described in `~/.jdkman/vendors.json`, so the list of
GitHub-backed distributions can be edited without a rebuild.

GitHub-backed vendors fall back to Foojay automatically: when the release feed
fails (network error or GitHub rate limit) or has no matching build, the same
distribution is queried through Foojay, so `jdk search` and `jdk install` keep
working. Only when both sources fail is the vendor listed as `Not searched`.

### Maven

Versions are read from Maven Central metadata
(`https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/maven-metadata.xml`)
and the archive `apache-maven-<version>-bin.zip` is downloaded from the same
repository with its `.sha512` checksum.

### Gradle

Versions are read from `https://services.gradle.org/versions/all`; snapshots,
nightlies and broken releases are skipped. The `downloadUrl` of each release is
used (normally `https://services.gradle.org/distributions/gradle-<version>-bin.zip`)
with the checksum from the same catalog.

## Data directory

Everything is stored below `~/.jdkman` by default:

```
~/.jdkman/
├── jdks/             installed JDKs
├── tools/            installed Maven and Gradle versions
├── downloads/        cached archives
├── cache/            catalog caches
├── logs/jdkman.log   application log
├── shell/            generated env.sh / env.ps1 / env.cmd
├── current -> ...    global JDK link
├── current-maven -> ...
├── current-gradle -> ...
├── config.json       defaults
├── vendors.json      editable vendor definitions
├── global.json       global JDK environment state
└── toolenv.json      Maven/Gradle environment state
```

Override the home with `JDKMAN_HOME` or `--jdkman.home=<dir>`.

## Configuration

`src/main/resources/application.yml` contains the defaults:

| Property | Environment variable | Default |
| --- | --- | --- |
| `jdkman.home` | `JDKMAN_HOME` | `~/.jdkman` |
| `jdkman.catalog.jdk-provider` | `JDKMAN_JDK_PROVIDER` | `auto` (`auto`, `adoptium`, `foojay`) |
| `jdkman.catalog.foojay-base-url` | | `https://api.foojay.io` |
| `jdkman.catalog.adoptium-base-url` | | `https://api.adoptium.net` |
| `jdkman.catalog.maven-base-url` | | Maven Central |
| `jdkman.catalog.gradle-base-url` | | `https://services.gradle.org` |

GitHub-backed vendors (SAP Machine, Semeru, Liberica, Dragonwell, Kona,
GraalVM) use `JDKMAN_GITHUB_TOKEN` or `GITHUB_TOKEN` when present to avoid
anonymous rate limits.

Vendors are read from `~/.jdkman/vendors.json`. The file is created with the
built-in defaults on first run and is never overwritten.

## Project layout

```
src/main/java/dev/jdkman/
├── archive/    zip/tar.gz extraction
├── catalog/    Foojay, Adoptium, Zulu, Corretto, Microsoft, GitHub, Maven, Gradle catalogs
├── config/     Spring configuration and properties
├── domain/     versions, platforms, tool registry
├── doctor/     diagnostics
├── env/        global JDK/tool links, PATH and shell integration
├── fetch/      HTTP client, downloader, checksum verification
├── install/    JDK and tool installers
├── service/    ManagerService: application operations used by commands
├── shell/      Spring Shell command classes
└── store/      JSON stores and directory layout

src/assembly/   assembly descriptor for the dist archive
src/dist/bin/   launchers used inside the bundled-runtime distribution
scripts/        build, install and smoke-test helpers
```

`ManagerService` contains the behaviour that the old TUI `EffectExecutor`
performed; commands only parse arguments and format output. This keeps a
future TUI able to reuse the same service layer.
