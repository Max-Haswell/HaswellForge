# Анализ репозитория Haswell-Forge (ветка `arena/f87fbb7c-haswell-forge`)

Дата анализа: 2026-12-30 · Базовый коммит: `9274e4fe435cb415099a8216c1b42235f185443e`

> **Статус:** большинство найденных рисков устранено; подробная таблица применённых исправлений и оставшихся ограничений — в [SECURITY.md](SECURITY.md), проверка регрессий — `python3 scripts/validate-repo.py`.

---

## 1. Главный вывод

Ветка представляет собой **снимок upstream MinecraftForge 1.7.10** (последний коммит ветки `1.7.10` от 08.06.2017) без единой собственной правки:

* в локальной истории ровно **1 коммит** (`9274e4f «Fix log4j configuration»`), содержащий весь снимок дерева целиком (squashed import);
* полное сравнение дерева с архивом upstream-коммита `9274e4f` показало **побитовое совпадение всех файлов** (расхождений нет);
* рабочее дерево чистое, PR и issues в форке отсутствуют, репозиторий создан 30.12.2026.

То есть «Haswell-Forge» на данный момент — это не форк с доработками, а база 1.7.10, готовая к внесению изменений. Ключевой риск базы: **зависимость от уязвимого Log4j 2.0-beta9 (Log4Shell)** и неактуальная инфраструктура сборки 2014–2017 гг.

---

## 2. Состав и архитектура

| Категория | Значение |
|---|---|
| Отслеживаемых файлов | 876 (~11 МБ на диске) |
| Java-исходников | 458 файлов, 64 515 строк (ср. 141 строка/файл) |
| Патчей Minecraft/FML | 323 файла (`*.patch`, `*.patch.2`), 22 788 строк |
| JSON-дескрипторов | 25 (24 launch JSON версий 1.6–1.7.10 + `fml/conf/exceptor.json`) |
| Тестовых Java-файлов | 7 (из них 7 методов `@Test`) |
| Лицензии | Minecraft Forge Public License v1.0 (Forge), LGPL v2.1 (FML), лицензии Paulscode/IBXM |

**Структура:**

* `src/main/java/net/minecraftforge/**` (~24 891 строка) — Forge API: события, реестры, конфиги (`Configuration.java` — 1 723 строки), чанки (`ForgeChunkManager.java` — 1 074), OreDictionary,FluidRegistry, модель/рендер, размер `ForgeVersion = 10.13.4.0`.
* `src/main/java/ibxm/**`, `src/main/java/paulscode/**` (~3 781 строка) — встроенное аудио ( codec IBXM / SoundSystem).
* `patches/minecraft/net/**` — **243 патча** на декомпилированный Minecraft, подключаемые через ForgeGradle (`forgedev`).
* `fml/` — подпроект Forge Mod Loader: `fml/src/main/java/cpw/mods/fml/**` (~35 319 строк), 68 патчей Minecraft + 12 патчей в `fml/conf/patches`, mappings (`joined.srg`, `joined.exc`, `fields.csv`, `methods.csv`, MCP 9.05), `fml/jsons/**`, `fml/install/**`.
* `fml/src/main/resources/log4j2.xml` — конфигурация логирования (единственный XML-конфиг логирования в репозитории).

**Точки входа:** `cpw.mods.fml.common.launcher.FMLTweaker` / `FMLServerTweaker`, `cpw.mods.fml.relauncher.ServerLaunchWrapper`, `net.minecraftforge.common.ForgeModContainer`.

---

## 3. Коммит HEAD и логирование

Коммит `9274e4f «Fix log4j configuration»` (mezz, 08.06.2017) изменил **ровно одну строку** в `fml/src/main/resources/log4j2.xml`:

```diff
-        <Queue name="ServerGuiConsole">
+        <Queue name="ServerGuiConsole" ignoreExceptions="true">
```

Это исправление стабильности GUI-консоли сервера (исключение в appender'е не должно ломать логирование), **а не исправление уязвимости Log4j**. В конфиге используется `Routing` с `$${ctx:side}` и `RollingRandomAccessFile` в `logs/`, `MarkerFilter` для `NETWORK_PACKETS`.

---

## 4. Сборка и среда

* `build.gradle` и `fml/build.gradle`: Gradle + плагины `forgedev`/`fmldev` из `net.minecraftforge.gradle:ForgeGradle:1.2-SNAPSHOT`, Minecraft `1.7.10`, MCP `9.05`, `jreMinVersion = '1.6.0'`.
* `gradlew` в корне корректно ссылается на `fml/gradle/wrapper/gradle-wrapper.jar` → Gradle **2.0** (`fml/gradle/wrapper/gradle-wrapper.properties`); отдельного `gradle/wrapper/` в корне нет, но это не ломает запуск.
* **Проблемы инфраструктуры:**
  1. Репозиторий `https://oss.sonatype.org/content/repositories/snapshots/` в обоих `build.gradle` **не существует с 30.06.2025** (OSSRH закрыт) [1](https://central.sonatype.org/pages/ossrh-eol/). Зависимость `ForgeGradle:1.2-SNAPSHOT` resolver'ом не будет найдена без зеркала/локального артефакта.
  2. `http://files.minecraftforge.net/maven` (без TLS) в `buildscript` обоих модулей — риск подмены артефактов сборки и неработоспособность в сетях с блокировкой plaintext HTTP.
  3. `.gitattributes` задаёт `*.gradle text eol=crlf`, что неудобно для diff/патчей в Linux-среде.
  4. В текущей среде **отсутствуют `java`/`javac`**, поэтому сборка и тесты не запускались; даже при наличии JDK Gradle 2.0 несовместим с современными JDK (требуется JDK 7/8 и старые для этого версии ForgeGradle сервисы).

---

## 5. Безопасность (приоритетная зона)

| # | Уровень | Находка | Доказательство |
|---|---|---|---|
| S1 | **Критический** | `log4j-core:2.0-beta9` и `log4j-api:2.0-beta9` в стартовых JSON (все `1.7.10*.json`). Версия входит в диапазон **CVE-2021-44228 (Log4Shell)**: RCE через JNDI-подстановку в сообщениях/параметрах лога; удалённый игрок/мод может передать управляемую строку в чат/логи [2](https://www.cve.org/CVERecord?id=CVE-2021-44228). | `fml/jsons/1.7.10.json:80,83`; `fml/src/main/resources/log4j2.xml` |
| S2 | **Высокий** | Проверка версии Forge идёт по **plaintext HTTP** без подписи/проверки целостности: `URL("http://files.minecraftforge.net/maven/.../promotions_slim.json")`, результат парсится Gson и влияет на статус/рекомендацию обновления. MITM может подменить ответ. | `src/main/java/net/minecraftforge/common/ForgeVersion.java:89` |
| S3 | **Средний** | Отпечатки сертификатов модов вычисляются через **SHA-1** (`MessageDigest.getInstance("SHA-1")`) — коллизионно-уязвимый алгоритм для идентификации подписанных модов. | `fml/src/main/java/cpw/mods/fml/common/CertificateHelper.java:31,47` |
| S4 | **Средний** | При Format-обработке чата URL без схемы автоматически получает префикс `http://` → кликабельные ссылки в чате по умолчанию незашифрованные. | `src/main/java/net/minecraftforge/common/ForgeHooks.java:419` |
| S5 | **Средний** | Устаревшие зависимости 2013–2014 гг. в манифесте: `netty-all:4.0.10.Final`, `guava:15.0`, `commons-compress:1.8.1`, `httpclient:4.3.3`, `gson:2.2.4`, `authlib:1.5.21`, `log4j 2.0-beta9`. Требуют аудита по CVE до публикации сервера/модпака. | `fml/jsons/1.7.10.json` |
| S6 | **Низкий/инфо** | Расширение прав через рефлексию и ASM-трансформеры по дизайну FML (`AccessTransformer`, `CoreModManager`, `FMLDeobfuscatingRemapper`); произвольный загружаемый мод/JAR исполняет код в JVM — доверять можно только проверенным источникам. Явного Zip Slip в проверенных путях распаковки не обнаружено (`ZipperUtil` только создаёт архив). | `fml/src/main/java/cpw/mods/fml/common/ZipperUtil.java`, `fml/src/main/java/cpw/mods/fml/relauncher/` |

**Важно про S1:** правка `ignoreExceptions="true"` в HEAD не закрывает Log4Shell. Эффективная митигация — обновление `log4j-api`/`log4j-core` до **2.3.1** (последний security-релиз для Java 6, убирающий JNDI-подстановку) либо **2.12.3 / 2.17.1** при переходе рантайма на Java 8+, либо удаление класса `JndiLookup` из `log4j-core` для совместимости с текущим API 2.0-beta9. Флаг `log4j2.formatMsgNoLookups` в 2.0-beta9 не поддерживается.

---

## 6. Качество кода и тестирование

* **Тесты:** 7 файлов, 7 `@Test` (`EnumHelperTest`, `TestNetStuff`, `SimpleNetTester`) на 458 классов — покрытие символическое; нет тестов загрузки модов, патчей, реестров, конфигов и сетевого протокола в CI.
* **Нет CI-конфигурации** (`.github/workflows`, Travis/Jenkins file в репозитории отсутствуют), нет статического анализатора, нетdependency-lock/проверки контрольных сумм.
* **Технический долг:** 83 `@Deprecated`, 29 `TODO/FIXME/HACK`, только 20 блоков `synchronized` на ~64,5 тыс. строк (потенциальные гонки в загрузчике/реестрах требуют отдельного аудита).
* **Крупные «god-classes»:** `GuiConfigEntries.java` (1 798), `Configuration.java` (1 723), `Property.java` (1 143), `Loader.java` (1 086), `ForgeChunkManager.java` (1 074), `GameData.java` (1 039), `FMLClientHandler.java` (1 023).
* Патчи на Minecraft (323 файла / ~22,8 тыс. строк) — наиболее уязвимое место при каждом обновлении MCP/маппингов: конфликты и `.rej` при ребазе (`*.rej` в `.gitignore`). В репозитории `.rej`/`.orig` нет.

---

## 7. Рекомендации по приоритету

**P0 — безопасность**
1. Устранить Log4Shell: заменить `log4j-core`/`log4j-api` во всех `fml/jsons/1.7.10*.json` на 2.3.1 (Java 6) или 2.12.3/2.17.1 (Java 8+) **и** проверить совместимость `org.apache.logging.log4j.core.helpers.Integers` (используется в `FMLNetworkHandler.java:30`, `FMLProxyPacket.java:14` — в новых версиях класс перемещён). Альтернатива для минимального форка — вырезать `JndiLookup` из сборки.
2. Перевести `ForgeVersion.startVersionCheck()` на HTTPS и добавить таймауты/валидацию ответа.
3. Заменить SHA-1 в `CertificateHelper` на SHA-256 (с учётом формата существующих списков подписей модов).

**P1 — сборка**
4. Заменить мёртвый `oss.sonatype.org/snapshots` и зафиксировать версию `ForgeGradle` (вместо `1.2-SNAPSHOT`), перевести `files.minecraftforge.net/maven` на HTTPS; подготовить JDK 8 + локальное зеркало артефактов для воспроизводимой сборки.
5. Добавить минимальный CI (компиляция + `EnumHelperTest`/`TestNetStuff`) и проверку целостности патчей.

**P2 — развитие форка**
6. Зафиксировать цель форка (какие именно изменения planned: оптимизация, совместимость, безопасность) и вести изменения отдельными атомарными коммитами поверх `9274e4f`, а не squashed-импортом; это упростит ребазу на upstream и код-ревью.
7. Провести аудит устаревших зависимостей из `fml/jsons/1.7.10.json` и краткий аудит конкурентности в `Loader`/`GameData`/`FMLClientHandler`.

---

## 8. Ограничения анализа

* Сборка, запуск и модульные тесты **не выполнялись** (в среде нет JDK; внешние Maven-репозитории 1.7.10 недоступны).
* Сравнение с upstream выполнено по архиву точного коммита `9274e4f` через GitHub API/codeload; расхождений не найдено.
* Аудит CVE по всем transitive-зависимостям и полный аудит 323 патчей не проводились — это отдельные задачи.
