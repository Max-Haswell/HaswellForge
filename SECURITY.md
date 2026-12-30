# Безопасность и статус устранения рисков

Документ описывает изменения, внесённые после первичного анализа (`ANALYSIS.md`), и оставшиеся ограничения.

## Устранено

| ID | Было | Стало |
|---|---|---|
| S1 | `log4j-api/core:2.0-beta9` в 13 launcher JSON (CVE-2021-44228 и др.) | `2.3.1` во всех `fml/jsons/*.json`. Релиз 2.3.1 для Java 6 отключает JNDI-подстановки по умолчанию и исправляет CVE-2021-44228, CVE-2021-45046, CVE-2021-45105, CVE-2021-44832. Запрет на откат проверяется `scripts/validate-repo.py`. |
| S1 (API) | FML импортировал внутренний `org.apache.logging.log4j.core.helpers.Integers` (в 2.3.1 класс перемещён) | Добавлен `FMLPropertyInts` на базе `com.google.common.primitives.Ints`; `FMLNetworkHandler` и `FMLProxyPacket` больше не зависят от внутренних классов Log4j. |
| S2 | `ForgeVersion` обращался к `http://files.minecraftforge.net/.../promotions_slim.json` без таймаутов и проверки структуры | HTTPS, connect/read таймауты 10 с, ограничение ответа 1 МиБ, проверка типа JSON, `finally`-закрытие потока, `volatile status/target`, daemon-поток. |
| S2 (доп.) | 8 installer JSON (`*-rel.json`) и `README.txt` использовали `http://files.minecraftforge.net` | Переведены на HTTPS (включая `mirror-brand.list` и URL библиотек установщика). |
| S3 | Только SHA-1 в `CertificateHelper` | Добавлены `getSha256Fingerprint(Certificate)` и `getSha256Fingerprint(ByteBuffer)`; старые `getFingerprint` помечены `@Deprecated` и сохранены для совместимости. |
| S4 | Автодополнение схемы чат-ссылок через `http://` | По умолчанию `https://` (`ForgeHooks.java`); явные `http://` ссылки не меняются. |
| P1 | Мёртвый репозиторий `oss.sonatype.org/snapshots`, plaintext `files.minecraftforge.net/maven`, незакреплённый `ForgeGradle:1.2-SNAPSHOT` | `https://maven.minecraftforge.net/releases/` + `ForgeGradle:1.2.3` во всех трёх `build.gradle`; ссылка на лицензию LGPL переведена на HTTPS. |
| P2 | Отсутствовали CI и проверки регрессий | `scripts/validate-repo.py` (JSON, XML, патчи, баланс разделителей Java, запрет уязвимых версий/HTTP/OSSRH) + `.github/workflows/validate.yml`. |

## Остальные находки и ограничения

* **SHA-1 в `FMLSanityChecker` (S3, частично).** В коде захардкожены SHA-1-отпечатки сертификатов FML/Forge/Minecraft, а сторонние списки подписей модов используют SHA-1. Переход проверки на SHA-256 требует наличия соответствующих SHA-256-отпечатков этих сертификатов; добавление нового SHA-256 API позволяет мигрировать без сломы текущих установок, но сами константы пока не заменены.
* **Устаревшие рантайм-зависимости (S5).** `netty-all:4.0.10.Final`, `guava:15.0`, `commons-compress:1.8.1`, `httpclient:4.3.3`, `gson:2.2.4`, `authlib:1.5.21` не менялись вслепую: обновление может сломать совместимость с Minecraft 1.7.10, Java 6 и Mojang authlib, а провести загрузку/тесты в текущей среде невозможно (нет JDK). Рекомендуется аудит и обновление на стенде с JDK 8 и полным набором тестов; `authlib` привязан к версии игры и не подлежит произвольной замене.
* **Конкурентность и технический долг (P2).** 20 блоков `synchronized` на ~64,5 тыс. строк, 83 `@Deprecated`, 29 `TODO/FIXME`; правки в `Loader`, `GameData`, `FMLClientHandler` требуют компиляции и нагрузочного тестирования, поэтому не выполнялись вслепую.
* **Сборка.** Для полной сборки нужны JDK 8 и доступ к ForgeGradle 1.2.3 / MCP 9.05 / сервисам Minecraft; в песочнице JDK отсутствует. Локальная проверка: `python3 scripts/validate-repo.py`.

## Рекомендация при эксплуатации

1. Не включать `log4j2.enableJndiLookup`, `log4j2.enableJndiJms`, `log4j2.enableJndiContextSelector`; не понижать Log4j ниже 2.3.1.
2. Запускать `python3 scripts/validate-repo.py` перед релизом (автоматически выполняется в CI).
3. При обновлении зависимостей из `fml/jsons/1.7.10*.json` проверять целостность и совместимость с Mojang `QueueLogAppender` (`packages="com.mojang.util"` в `log4j2.xml`).
