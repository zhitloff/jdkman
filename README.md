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

Building a self-contained distribution requires JDK 27, but the resulting
package includes its own trimmed Java runtime and runs on a machine where no
Java is installed.

```sh
./mvnw -Pdist -DskipTests verify
./scripts/install.sh
```

The distribution is produced at `target/jdkman-<version>-dist.zip` (and
`.tar.gz`) and contains:

```
jdkman-<version>/
├── jdkman.jar
├── runtime/        jlink Java runtime (java.base, java.net.http, ...)
└── bin/
    ├── jdkman
    └── jdkman.bat
```

`scripts/install.sh` unpacks it to `~/.local/lib/jdkman` and creates the
launcher `~/.local/bin/jdkman`. Override the locations with
`JDKMAN_INSTALL_DIR` and `JDKMAN_BIN_DIR`, or install an already built archive:

```sh
./scripts/install.sh target/jdkman-0.3.0-dist.zip
```

Smoke test the archive without relying on an external `java`:

```sh
./scripts/smoke-test-dist.sh target/jdkman-0.3.0-dist.zip
```

## Run

Interactive shell:

```sh
./mvnw spring-boot:run
# or, after packaging:
java -jar target/jdkman-0.3.0.jar
```

One command and exit (interactive mode is disabled automatically when a
command is supplied):

```sh
java -jar target/jdkman-0.3.0.jar jdk list
java -jar target/jdkman-0.3.0.jar jdk search 21
java -jar target/jdkman-0.3.0.jar env status
java -jar target/jdkman-0.3.0.jar doctor
```

`--version` and `--help` work before Spring starts:

```sh
java -jar target/jdkman-0.3.0.jar --version
java -jar target/jdkman-0.3.0.jar --help
```

Leading `--key=value` options are passed to Spring Boot, for example:

```sh
java -jar target/jdkman-0.3.0.jar --jdkman.home=/tmp/jdkman-home jdk list
```

## Commands

Start jdkman from a terminal with the `jdkman` command (after installing the
distribution) or `java -jar target/jdkman-0.3.0.jar` when running the built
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

When a vendor cannot be reached (for example after the GitHub API rate limit is
hit) its name is listed after the table as `Not searched: ...`, details go to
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
