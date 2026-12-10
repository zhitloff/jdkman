# jdkman

[English](README.md) | **Русский**

Менеджер версий JDK, Maven и Gradle для командной строки. Обеспечивает работу
с каталогами, загрузку, установку, хранение и управление окружением через
команды Spring Shell.

- Java 27
- Spring Boot 4.2
- Spring Shell 4

TUI намеренно пока не входит в этот проект.

## Сборка

```sh
./mvnw verify
```

Для сборки требуется JDK 27 (`maven.compiler.release=27`). Maven wrapper
скачивает Maven 3.9 при первом использовании.

Запустить только тесты:

```sh
./mvnw test
```

## Установка со встроенной средой Java

Опубликованный дистрибутив несёт собственный урезанный runtime Java, поэтому
для установки и запуска jdkman JDK не нужен вовсе. На macOS и Linux с `curl`:

```sh
curl -fsSL https://raw.githubusercontent.com/zhitloff/jdkman/master/scripts/install.sh | sh
```

Скрипт скачивает последний релиз для этой машины (macOS или Linux, arm64 или
x64), сверяет его SHA-256 и устанавливает в `~/.local/lib/jdkman` с лаунчером
`~/.local/bin/jdkman`. Для каждой платформы публикуется отдельный архив, так
как встроенный runtime на неё рассчитан.

В Windows используйте установщик PowerShell:

```powershell
$installer = Join-Path $env:TEMP 'install-jdkman.ps1'
Invoke-WebRequest https://raw.githubusercontent.com/zhitloff/jdkman/master/scripts/install.ps1 -OutFile $installer
& $installer
```

Он выбирает архив `windows-x64` или `windows-arm64`, устанавливает jdkman в
`%LOCALAPPDATA%\jdkman`, добавляет его каталог `bin` в пользовательский `PATH`
и не требует JDK. Тот же скрипт принимает `-Release v0.6.0`, `-Archive
path\to\jdkman-0.6.0-dist.zip` и `-Build` из репозитория.

Из репозитория:

```sh
./scripts/install.sh                  # локальная сборка при наличии JDK 27,
                                      # иначе последний опубликованный релиз
./scripts/install.sh --release        # всегда последний релиз
./scripts/install.sh --release v0.6.0 # конкретный релиз
./scripts/install.sh --build          # принудительная локальная сборка (JDK 27)
./scripts/install.sh target/jdkman-0.6.0-dist.zip
```

Для сборки нужен JDK 27; скрипт использует `JAVA_HOME`, если это JDK 27, иначе
JDK 27, установленный в `~/.jdkman/jdks`. Архивы создаются в
`target/jdkman-<version>-dist.zip` и `.tar.gz` и содержат:

```
jdkman-<version>/
├── jdkman.jar
├── runtime/        jlink Java runtime (java.base, java.net.http, ...)
└── bin/
    ├── jdkman
    └── jdkman.bat
```

В релизных архивах в имени указана платформа
(`jdkman-<version>-<platform>-dist.zip`); `scripts/install.sh` и
`scripts/install.ps1` выбирают подходящий для текущей машины.

Переопределить расположение можно с помощью `JDKMAN_INSTALL_DIR` и
`JDKMAN_BIN_DIR`.

Проверка архива без внешней `java`:

```sh
./scripts/smoke-test-dist.sh target/jdkman-0.6.0-dist.zip
```

### Публикация релиза

Запушьте исходники и поставьте тег с версией из `pom.xml`; GitHub Actions
соберёт дистрибутив для macOS (arm64, x64), Linux (arm64, x64) и Windows (x64,
arm64), сверит тег с `pom.xml`, прогонит smoke-тест каждого архива и приложит
архивы вместе с контрольными суммами `.sha256`:

```sh
git push origin master
./scripts/release.sh
```

## Запуск

Интерактивная оболочка:

```sh
./mvnw spring-boot:run
# или, после упаковки:
java -jar target/jdkman-0.6.0.jar
```

Одна команда и выход (интерактивный режим отключается автоматически, если
передана команда):

```sh
java -jar target/jdkman-0.6.0.jar jdk list
java -jar target/jdkman-0.6.0.jar jdk search 21
java -jar target/jdkman-0.6.0.jar env status
java -jar target/jdkman-0.6.0.jar doctor
```

`--version` и `--help` работают до запуска Spring:

```sh
java -jar target/jdkman-0.6.0.jar --version
java -jar target/jdkman-0.6.0.jar --help
```

Опции `--key=value` в начале аргументов передаются Spring Boot, например:

```sh
java -jar target/jdkman-0.6.0.jar --jdkman.home=/tmp/jdkman-home jdk list
```

## Команды

jdkman запускается из терминала командой `jdkman` (после установки из
дистрибутива) или `java -jar target/jdkman-0.6.0.jar`, если приложение
запускается из собранного архива. Без аргументов открывается интерактивная
оболочка: она выводит приглашение `shell:>` и ждёт ввода команд из таблиц
ниже.

```text
$ jdkman
shell:> jdk list
shell:> jdk search 21
shell:> quit
```

Команды вводятся по одной прямо в приглашении `shell:>` и выполняются сразу
(приглашение появляется снова). `help` показывает список всех команд,
`quit` или `exit` закрывают оболочку. Команду можно передать и в строке
запуска — `jdkman jdk list` — тогда jdkman выполнит её и завершится без
приглашения.

### JDK

| Команда | Описание |
| --- | --- |
| `jdk list` | Список установленных JDK; `*` отмечает версию по умолчанию |
| `jdk search [query] [--distro v\|all] [--ea] [--all] [--refresh] [--limit n]` | Поиск доступных сборок |
| `jdk install <spec> [--ea] [--force]` | Установить JDK |
| `jdk default <id>` / `jdk default --clear` | Задать или сбросить глобальную версию по умолчанию |
| `jdk uninstall <id>` | Удалить установленный JDK |
| `jdk distros [--refresh]` | Показать известные дистрибутивы |

`<spec>` принимает `21`, `temurin-21`, `temurin@21`, `zulu@25`, полную версию
вида `temurin-21.0.5+11`, а `--ea` разрешает сборки early-access.

Без `--distro` поиск идёт по дистрибутиву по умолчанию (`temurin`), а
`--distro all` опрашивает сразу все вендоры из `vendors.json`:

```text
shell:> jdk search --distro all --limit 200
shell:> jdk search zulu@25
```

Если вендор недоступен и через свою ленту, и через Foojay (например, исчерпан
лимит GitHub API и Foojay не отвечает), его имя выводится после таблицы строкой
`Not searched: ...`, а подробности пишутся в `~/.jdkman/logs/jdkman.log`;
остальные вендоры показываются как обычно.

### Maven и Gradle

| Команда | Описание |
| --- | --- |
| `tool list [maven\|gradle\|all]` | Список установленных версий |
| `tool available <maven\|gradle> [--limit n]` | Список версий из каталога |
| `tool install <maven\|gradle> <version> [--force]` | Установить версию |
| `tool default <maven\|gradle> <version>` | Задать глобальную версию по умолчанию |
| `tool unset <maven\|gradle>` | Сбросить глобальную версию по умолчанию |
| `tool uninstall <maven\|gradle> <version>` | Удалить версию |

### Окружение и диагностика

| Команда | Описание |
| --- | --- |
| `env status` | Показать текущие ссылки JDK/Maven/Gradle и `JAVA_HOME` |
| `env activate [--shell sh\|powershell\|cmd]` | Создать скрипт активации и вывести команду его подключения |
| `env init [--shell ...] [--profile path]` | Добавить блок в профиль оболочки |
| `env uninstall [--shell ...] [--profile path]` | Удалить блок из профиля оболочки |
| `env scripts` | Перегенерировать `env.sh`, `env.ps1` и `env.cmd` |
| `doctor [-v]` | Диагностика установки и окружения |

Пример первого запуска:

```sh
jdk search 21
jdk install temurin-21
jdk default temurin-21.0.13.1+2
env init
env activate
source ~/.jdkman/activate.sh
```

## Источники сборок

jdkman скачивает только официальные сборки; ничего не зеркалируется и не
пересобирается локально. Каталоги запрашиваются по сети и кэшируются в памяти
на 10 минут (список дистрибутивов дополнительно сохраняется в
`~/.jdkman/cache`), а скачанный архив проверяется по контрольной сумме, если
источник её публикует.

### JDK

При провайдере по умолчанию `auto` известный дистрибутив запрашивается напрямую
в его API, остальные — через Foojay:

| Дистрибутив | Источник |
| --- | --- |
| `temurin` (по умолчанию) | Adoptium API, `https://api.adoptium.net` |
| `zulu` | Azul Metadata API, `https://api.azul.com/metadata/v1` |
| `corretto` | хост загрузок Amazon Corretto, `https://corretto.aws` |
| `microsoft` | ссылки Microsoft OpenJDK, `https://aka.ms` |
| `sap_machine` | GitHub releases, `SAP/SapMachine` |
| `semeru` | GitHub releases, `ibmruntimes/semeru<major>-binaries` |
| `graalvm` | GitHub releases, `graalvm/graalvm-ce-builds` |
| `liberica` | GitHub releases, `bell-sw/Liberica` |
| `dragonwell` | GitHub releases, `dragonwell-project/dragonwell<major>` |
| `kona` | GitHub releases, `Tencent/TencentKona-<major>` |
| любой другой | Foojay Disco v3 API, `https://api.foojay.io/disco/v3.0` |

Маршрутизацию можно изменить: `JDKMAN_JDK_PROVIDER=adoptium` оставляет только
каталог Adoptium (Temurin), а `JDKMAN_JDK_PROVIDER=foojay` отправляет все
запросы в Foojay. Вендоры описаны в `~/.jdkman/vendors.json`, поэтому список
дистрибутивов на GitHub можно править без пересборки.

Для вендоров на GitHub автоматически используется запасной источник Foojay:
если лента релизов недоступна (сеть или лимит GitHub API) или в ней нет
подходящей сборки, тот же дистрибутив запрашивается через Foojay, поэтому
`jdk search` и `jdk install` продолжают работать. Вендор попадает в список
`Not searched` только когда недоступны оба источника.

### Maven

Версии читаются из метаданных Maven Central
(`https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/maven-metadata.xml`),
а архив `apache-maven-<version>-bin.zip` скачивается из того же репозитория
вместе с контрольной суммой `.sha512`.

### Gradle

Версии читаются из `https://services.gradle.org/versions/all`; snapshot,
nightly и сломанные релизы пропускаются. Используется `downloadUrl` релиза
(обычно `https://services.gradle.org/distributions/gradle-<version>-bin.zip`)
и контрольная сумма из того же каталога.

## Каталог данных

По умолчанию всё хранится в `~/.jdkman`:

```
~/.jdkman/
├── jdks/             установленные JDK
├── tools/            установленные версии Maven и Gradle
├── downloads/        кэш архивов
├── cache/            кэш каталогов
├── logs/jdkman.log   лог приложения
├── shell/            сгенерированные env.sh / env.ps1 / env.cmd
├── current -> ...    ссылка на глобальный JDK
├── current-maven -> ...
├── current-gradle -> ...
├── config.json       значения по умолчанию
├── vendors.json      редактируемые определения вендоров
├── global.json       состояние глобального окружения JDK
└── toolenv.json      состояние окружения Maven/Gradle
```

Переопределить домашний каталог можно с помощью `JDKMAN_HOME` или
`--jdkman.home=<dir>`.

## Конфигурация

`src/main/resources/application.yml` содержит значения по умолчанию:

| Свойство | Переменная окружения | Значение по умолчанию |
| --- | --- | --- |
| `jdkman.home` | `JDKMAN_HOME` | `~/.jdkman` |
| `jdkman.catalog.jdk-provider` | `JDKMAN_JDK_PROVIDER` | `auto` (`auto`, `adoptium`, `foojay`) |
| `jdkman.catalog.foojay-base-url` | | `https://api.foojay.io` |
| `jdkman.catalog.adoptium-base-url` | | `https://api.adoptium.net` |
| `jdkman.catalog.maven-base-url` | | Maven Central |
| `jdkman.catalog.gradle-base-url` | | `https://services.gradle.org` |

Вендоры на основе GitHub (SAP Machine, Semeru, Liberica, Dragonwell, Kona,
GraalVM) используют `JDKMAN_GITHUB_TOKEN` или `GITHUB_TOKEN`, если они заданы,
чтобы не упираться в лимиты анонимных запросов.

Вендоры читаются из `~/.jdkman/vendors.json`. Файл создаётся со встроенными
значениями по умолчанию при первом запуске и никогда не перезаписывается.

## Структура проекта

```
src/main/java/dev/jdkman/
├── archive/    распаковка zip/tar.gz
├── catalog/    каталоги Foojay, Adoptium, Zulu, Corretto, Microsoft, GitHub, Maven, Gradle
├── config/     конфигурация и свойства Spring
├── domain/     версии, платформы, реестр инструментов
├── doctor/     диагностика
├── env/        глобальные ссылки JDK/инструментов, PATH и интеграция с оболочкой
├── fetch/      HTTP-клиент, загрузчик, проверка контрольных сумм
├── install/    установщики JDK и инструментов
├── service/    ManagerService: операции приложения, используемые командами
├── shell/      классы команд Spring Shell
└── store/      JSON-хранилища и структура каталогов

src/assembly/   дескриптор сборки dist-архива
src/dist/bin/   лаунчеры внутри дистрибутива со встроенным runtime
scripts/        вспомогательные скрипты сборки, установки и smoke-тестов
```

`ManagerService` содержит поведение, которое выполнял старый TUI
`EffectExecutor`; команды только разбирают аргументы и форматируют вывод.
Это позволяет будущему TUI переиспользовать тот же слой сервисов.
