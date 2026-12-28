# Pathway: самостоятельный проект и локальная интеграция

Ветка `refactor/project-layout` от `a6d97a2`. Исходные stable/feature
ветки не меняются. Перенос пакетов не нужен: фактические исходники уже
лежат под `pathway.*`. Это миграция организации сборки и публикации,
а не переписывание сетевой библиотеки или изменение её ABI.

## Карта точных координат

| Модуль / артефакт | Был | Стал |
|---|---|---|
| `pathway-session` + `-jvm`, `-wasm-js` | `pathway.messaging` | Без изменений |
| `pathway-testkit` + `-jvm`, `-wasm-js` | `pathway.messaging` | Без изменений |
| `pathway-websocket-jvm` | `pathway.messaging` | Без изменений |
| `pathway-websocket-testkit-jvm` | Внутренний тестовый модуль, нет публикации | Без изменений |

Фактические пакеты `pathway.session`, `pathway.session.reconnect`,
`pathway.session.schedule`, `pathway.testkit`, `pathway.testkit.network`,
`pathway.websocket`, `pathway.websocket.jetty`, `pathway.websocket.reconnect`
сохранили имена и пути. В проверенной базе 129 Kotlin-файлов; корневого
`su.arial` не было. Java/ресурсы с legacy namespace отсутствуют.
Внутренние типы Jetty не перемещаются и не добавляются в публичное API.

`group=pathway.messaging`, `version=0.1.0-layout-SNAPSHOT`,
`description` задаются централизованно в root `gradle.properties`.
Единое значение версии выбирается на корне, все четыре модуля получают
ровно те же group/version/description. Приоритет переопределения:

1. `-PpublishingVersion=<версия>` (как Arc).
2. Совместимый старый аргумент `-PartifactVersion=<версия>` (если задан
   также canonical с другим значением, сборка отказывается).
3. `PUBLISHING_VERSION` из окружения.
4. Версия по умолчанию в root `gradle.properties`.

Convention-плагины `game.*` переименованы в собственные
`pathway.kmp-library`, `pathway.jvm-library`, `pathway.jvm-application`,
`pathway.publishing`. `pathway.base` назначает единые координаты.
`settings.gradle.kts` подключает только собственный `build-logic`:
нет composite build из другого репозитория и зависимости от его путей.
Внешние версии Kotlin, Gradle, Jetty и JDK не изменены.

## Локальная сборка (Windows)

Открыть каталог корня Pathway в IntelliJ IDEA как отдельный Gradle проект.
Использовать существующий Gradle Wrapper и JDK 25.

```powershell
.\gradlew.bat --no-daemon -Pkotlin.js.yarn=false check
.\gradlew.bat --no-daemon publishToMavenLocal
python verification/project-layout/verify_local_publications.py
```

По умолчанию Gradle публикует в стандартный Maven Local
(`%USERPROFILE%\.m2\repository` на Windows). Для отдельного локального
репозитория Gradle поддерживает `-Dmaven.repo.local=C:\...\repository`,
а проверка принимает `--repository <путь>`. Ни сервер, ни секреты,
ни ручная передача абсолютной staging-папки не нужны. Старые
`-PstagingRepository` и `publishAllPublicationsToStagingRepository`
удалены из текущей сборки; старые аудиты остаются историческим свидетельством.

В независимом проекте-потребителе:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        mavenLocal { content { includeGroup("pathway.messaging") } }
        mavenCentral()
    }
}
```

```kotlin
// build.gradle.kts (JVM)
dependencies {
    implementation("pathway.messaging:pathway-websocket-jvm:0.1.0-layout-SNAPSHOT")
}
```

Для KMP использовать `pathway.messaging:pathway-session:0.1.0-layout-SNAPSHOT`
в commonMain. Gradle выбирает варианты JVM/Wasm и связанные зависимости сам.
Тестовый `pathway-testkit` — такой же переносимый артефакт, не сетевой runtime.

В локальном профиле `publishToMavenLocal` не регистрирует удалённые
репозитории и не запрашивает credentials. CI проверяет те же семь
локальных публикаций в изолированном Maven Local runner, POM,
Gradle Module Metadata, JAR/KLIB/sources и зависимости с точно одной версией.
Это не обещание, что новое содержимое опубликовано сейчас: проверка
требует фактического запуска Gradle.

## Явная удалённая публикация (возможность, не автоматический шаг)

Штатный `.github/workflows/verify.yml` не публикует в сеть.
`.github/workflows/publish.yml` запускается только вручную
(`workflow_dispatch`), после проверки источников/тестов, при явном
выборе GitHub Packages, Reposilite или обоих и согласованной версии/канале.
Вручную из Gradle нужно явно передать `-PpublishRemote=true` и выбрать
именованную задачу конкретного репозитория, а не aggregate `publish`.

| Репозиторий | URL | Переменные окружения | Gradle properties |
|---|---|---|---|
| GitHub Packages | `https://maven.pkg.github.com/AxieFeat/Pathway` | `GITHUB_ACTOR` / встроенный `GITHUB_TOKEN` | `gpr.user`, `gpr.key`; опционально `githubRepository` |
| Reposilite | `https://repo.arial.su/snapshots` или `https://repo.arial.su/releases` | `REPOSILITE_USERNAME`, `REPOSILITE_TOKEN`, `PUBLISHING_CHANNEL` | `reposilite.user`, `reposilite.token`, `reposilite.channel` |

GitHub Actions использует встроенный токен с `packages: write`;
для Reposilite нужны только два указанных секрета. Никаких значений
секретов в репозитории. Версия `*-SNAPSHOT` отправляется только в
`snapshots`, остальные версии только в `releases`. Задачи:

- `publishAllPublicationsToGitHubPackagesRepository`
- `publishAllPublicationsToReposiliteRepository`

Удалённые repositories регистрируются только для явно запрошенной
именованной задачи вместе с флагом. Простой `publish` при удалённом
флаге отклоняется. Публикация не запускалась при миграции.
