# Безопасность и статус устранения рисков

Документ описывает изменения, внесённые после первичного анализа (`ANALYSIS.md`), и оставшиеся ограничения.

## Устранено

| ID | Было | Стало |
|---|---|---|
| S1 | `log4j-api/core:2.0-beta9` в 13 launcher JSON (CVE-2021-44228 и др.) | `2.3.1` во всех `fml/jsons/*.json`. Релиз 2.3.1 для Java 6 отключает JNDI-подстановки по умолчанию и исправляет CVE-2021-44228, CVE-2021-45046, CVE-2021-45105, CVE-2021-44832. Запрет на откат проверяется `scripts/validate-repo.py`. |
| S1 (API) | FML импортировал внутренний `org.apache.logging.log4j.core.helpers.Integers` (в 2.3.1 класс перемещён) | Добавлен `FMLPropertyInts` на базе `com.google.common.primitives.Ints`; `FMLNetworkHandler` и `FMLProxyPacket` больше не зависят от внутренних классов Log4j. |
| S2 | `ForgeVersion` обращался к `http://files.minecraftforge.net/.../promotions_slim.json` без таймаутов и проверки структуры | HTTPS, connect/read таймауты 10 с, ограничение ответа 1 МиБ, проверка типа JSON, `finally`-закрытие потока, `volatile status/target`, daemon-поток. В v4 проверка удалена полностью (см. S2 v4). |
| S2 (v4) | Автопроверка обновлений Forge: запрос к promotions_slim.json, параметр `disableVersionCheck` в forge.cfg, GUI-уведомления о новой версии | Полностью удалено в v4: сетевой код и поток проверки из `ForgeVersion`, вызов из `ForgeModContainer.preInit`, свойство и поле `disableVersionCheck`, строки локализации и отрисовка уведомлений в `ForgeHooksClient.renderMainMenu`. Остались только заготовки API совместимости (`getStatus()` всегда `UP_TO_DATE`, `getTarget()` всегда `null`, `startVersionCheck()` — пустой deprecated stub). Проверка обновлений отдельных модов через их `updateJSON` не затронута. |
| S3 (v5) | Загрузка Techne-моделей: чтение ZIP-записей через `ZipInputStream.available()` могло молча обрывать данные на границе буфера inflater'а; размер записи `-1` (data descriptor) вызывал `NegativeArraySizeException`; размер записи не ограничивался (zip-бомба) | Записи читаются полностью до конца через `read(byte[])` в `ByteArrayOutputStream` с лимитом 16 МиБ на запись; ошибка конфигурации XML-парсера теперь завершается `ModelFormatException` вместо молча пустой модели. |
| S2 (доп.) | 8 installer JSON (`*-rel.json`) и `README.txt` использовали `http://files.minecraftforge.net` | Переведены на HTTPS (включая `mirror-brand.list` и URL библиотек установщика). |
| S3 | Только SHA-1 в `CertificateHelper` | Добавлены `getSha256Fingerprint(Certificate)` и `getSha256Fingerprint(ByteBuffer)`; старые `getFingerprint` помечены `@Deprecated` и сохранены для совместимости. |
| S4 | Автодополнение схемы чат-ссылок через `http://` | По умолчанию `https://` (`ForgeHooks.java`); явные `http://` ссылки не меняются. |
| P1 | Мёртвый репозиторий `oss.sonatype.org/snapshots`, plaintext `files.minecraftforge.net/maven`, незакреплённый `ForgeGradle:1.2-SNAPSHOT` | `https://maven.minecraftforge.net/releases/` + `ForgeGradle:1.2.3` во всех трёх `build.gradle`; ссылка на лицензию LGPL переведена на HTTPS. |
| P2 | Отсутствовали CI и проверки регрессий | `scripts/validate-repo.py` (JSON, XML, патчи, баланс разделителей Java, запрет уязвимых версий/HTTP/OSSRH, проверка версий `6.0.0.0`/`v6`) + `.github/workflows/validate.yml`. |
| B1–B12 | Ошибки, найденные вторым проходом аудита кода (локаль, гонки в `EventBus`/`ListenerList`, утечки потоков, NPE/AIOOBE, `System.exit` в патчере) | Исправлены в релизе v2, список с решениями — в `BUGFIX-AUDIT.md`. |
| C1–C9 | Ошибки третьего прохода аудита (версионирование зависимостей, кодек сообщений, оставшиеся утечки потоков, проверка сертификатов, парсер конфигов, регистрация типов биомов) | Исправлены в релизе v3, список с решениями — в `BUGFIX-AUDIT.md`. |
| Совместимость Log4j 2.3.1 | Декомпилированный Minecraft 1.7.10 (`TwitchStream`) ссылался на удалённые `core.helpers.Integers`/`Strings` | Добавлены shim-классы `org.apache.logging.log4j.core.helpers.{Integers,Strings}` в `src/main/java`. |
| Релиз | — | Внутренняя версия `ForgeVersion = 6.0.0.0`, название и файл релиза — `v6` (`Haswell-Forge-v6.jar`, universal build; также публикуется готовый клиентский `Haswell-Forge-v6-client.jar` = чистый клиент 1.7.10 + содержимое universal, собирается `scripts/make-client-jar.py`, и drop-in копия universal с именем `forge-1.7.10-10.13.4.1614-1.7.10-universal.jar` для замены по пути `libraries/net/minecraftforge/forge/1.7.10-10.13.4.1614-1.7.10/` в клиентах GravitLauncher). Сборка автоматизирована в `.github/workflows/release.yml` (JDK 8, ForgeGradle 1.2.3, прогрев кэша `scripts/prime-fg-cache.py` для современных зеркал Mojang). Подробности исправлений v2–v6 — `BUGFIX-AUDIT.md`. |

## Остальные находки и ограничения

* **SHA-1 в `FMLSanityChecker` (S3, частично).** В коде захардкожены SHA-1-отпечатки сертификатов FML/Forge/Minecraft, а сторонние списки подписей модов используют SHA-1. Переход проверки на SHA-256 требует наличия соответствующих SHA-256-отпечатков этих сертификатов; добавление нового SHA-256 API позволяет мигрировать без сломы текущих установок, но сами константы пока не заменены.
* **Устаревшие рантайм-зависимости (S5).** `netty-all:4.0.10.Final`, `guava:15.0`, `commons-compress:1.8.1`, `httpclient:4.3.3`, `gson:2.2.4`, `authlib:1.5.21` не менялись вслепую: обновление может сломать совместимость с Minecraft 1.7.10, Java 6 и Mojang authlib, а провести загрузку/тесты в текущей среде невозможно (нет JDK). Рекомендуется аудит и обновление на стенде с JDK 8 и полным набором тестов; `authlib` привязан к версии игры и не подлежит произвольной замене.
* **Конкурентность и технический долг (P2).** В v2 синхронизированы `EventBus` и `ListenerList` (см. `BUGFIX-AUDIT.md`, B5–B6). Реестры `GameData`/`OreDictionary` по-прежнему без синхронизации: мутации идут только в фазе загрузки модов в один поток, а менять публичное API-поведение без нагрузочных тестов рискованно. Остаются ~83 `@Deprecated` и 29 `TODO/FIXME`.
* **Сборка.** Полная сборка выполняется в GitHub Actions на JDK 8: `scripts/prime-fg-cache.py` подставляет актуальные Mojang-зеркала для мёртвых S3-URL ForgeGradle 1.2.3, а `afterEvaluate` в `build.gradle` перенаправляет задачу `updateJson` на текущий launcher manifest. В локальной песочнице JDK нет, поэтому локально доступна проверка `python3 scripts/validate-repo.py`.

## Рекомендация при эксплуатации

1. Не включать `log4j2.enableJndiLookup`, `log4j2.enableJndiJms`, `log4j2.enableJndiContextSelector`; не понижать Log4j ниже 2.3.1.
2. Запускать `python3 scripts/validate-repo.py` перед релизом (автоматически выполняется в CI).
3. При обновлении зависимостей из `fml/jsons/1.7.10*.json` проверять целостность и совместимость с Mojang `QueueLogAppender` (`packages="com.mojang.util"` в `log4j2.xml`).
