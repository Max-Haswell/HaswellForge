# Правила ведения журнала аудита

Каждая находка пишется в таблице строго в две содержательные графы,
кратко — чтобы была понятна суть (правило для аудитов, SECURITY.md
и отчётов; тела релизов оформляются по отдельному правилу в конце
файла):

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|

* Графа «Ошибка»: сам дефект + при каких условиях проявляется +
  что делала (симптом: исключение/краш/тихая порча/неверное поведение)
  + место (файл, класс, метод) — одной-двумя фразами.
* Графа «Решение»: что именно изменено в коде и почему именно так,
  одной-двумя фразами; штатные пути не описанием «не затронуты»
  вслух, а по факту (правки только на ошибочных путях).

Тела страниц релизов этим правилом не охватываются: они оформляются
строго по образцу v16/v28 (см. «Оформление релизов (правило)»
в конце файла) — таблица «Описание изменений | Коммит» со ссылкой
на коммит, раздел «Установка» тремя пунктами, раздел «Содержание»
фиксированными формулировками.

Проверенные корректные области — отдельной строкой в «Проверено и
сознательно не изменено», чтобы находка не подавалась повторно как
новая. Коммит в виде «vN (XX1–XXn): ...» ссылается на пункты таблицы.

---

# Аудит ошибок кода, второй проход (релиз v2)

Документ фиксирует находки повторной проверки всего дерева исходников
(452 Java-файла, ~64 тыс. строк в `fml/src/main/java` и `src/main/java`):
что найдено, чем грозит и какое исправление внесено. Проверка велась
статическими паттернами (локаль, потоки, `System.exit`, пустые `catch`,
конкурентность) и ручным чтением ключевых классов
(`Loader`, `EventBus`, `ListenerList`, `MetadataCollection`,
`FMLModContainer`, `LanguageRegistry`, `FMLProxyPacket`,
`ClassPatchManager`, `FMLSanityChecker`, конфиг-система, реестры).
Компиляция всех правок проверяется автоматической сборкой релиза в CI
(GitHub Actions, JDK 8, ForgeGradle 1.2.3); локального JDK в песочнице нет.

## Исправлено в v2

| # | Находка | Где | Риск | Решение |
|---|---|---|---|---|
| B1 | Преобразования регистра без локали: `toUpperCase()`/`toLowerCase()` по умолчанию берут локаль системы | `BiomeDictionary.Type.getType`, `BiomeManager.BiomeType.getType`, `FMLServerHandler` (команды `/fml confirm`), `Property.isBooleanValue`, `SplashProgress.getHex`, константы в `FMLSanityChecker`; `String.format` в `ForgeVersion.getVersion`, `SimpleDateFormat` в `Configuration` | В турецкой локали буква «i» превращается в «İ/ı»: тип биома `ICY` не находится (создаётся дубликат enum), серверная команда `confirm` не распознаётся, цифры версии локализуются | Везде явный `Locale.ENGLISH`; в `Property` — `equalsIgnoreCase` |
| B2 | `fingerprint.equals(...)` при `null`-отпечатке (`CertificateHelper` возвращает `null` при ошибке кодировки сертификата) | `FMLSanityChecker` (3 сравнения) | NullPointerException в проверке подписи при битом сертификате | Сравнение от константы: `FMLFINGERPRINT.equals(fingerprint)` и т.п. |
| B3 | `certificates[0]` без проверки длины массива | `MinecraftDummyContainer.getSigningCertificate` | ArrayIndexOutOfBounds при пустом (но не null) массиве сертификатов Minecraft | Проверка `length > 0` |
| B4 | `MessageDigest.update(buffer)` потребляет позицию переданного `ByteBuffer` | `CertificateHelper.fingerprint(ByteBuffer, ...)` | Вызывающий код после вычисления отпечатка читает пустой остаток буфера | `digest.update(buffer.duplicate())` |
| B5 | Гонки в шине событий: `maxID++` без атомарности; проверка `containsKey` и мутация `ArrayList` слушателей без синхронизации; ошибка регистрации глоталась `printStackTrace()` в stderr | `EventBus` | Два объекта EventBus с одинаковым ID (коллизии списков), дубль-регистрации и потерянные слушатели при регистрации из нескольких потоков; мод думает, что зарегистрирован, хотя регистрация упала | `AtomicInteger` для ID; `synchronized` на `register`/`unregister`; ошибка пишется в лог FML с целью и типом события |
| B6 | Списки приоритетов `ListenerListInst` мутировались без синхронизации при параллельном чтении в `buildCache()`; замена массива `lists` при `resize` не была синхронизирована с доступами | `ListenerList` | ConcurrentModificationException при отправке события, «потеря» слушателя из-за перезаписи флага `rebuild`, ArrayIndexOutOfBounds во время resize | `synchronized` на методах экземпляров и `resizeLists`, на статическом `resize` и чтении `maxSize`; порядок захвата блокировок всегда «потомок → родитель» |
| B7 | Незакрытые `FileReader`/`FileWriter` для `fmlModState.properties`; `disableMod` падал с FileNotFoundException, если файла ещё не существовало | `Loader.loadModStates`, `Loader.disableMod`, `Loader.readInjectedDependencies` | Утечки дескрипторов (на Windows — блокировка файла), отключение мода не сохранялось при первом запуске | Закрытие в `finally`; чтение только при существующем файле |
| B8 | `ZipFile` и входной поток не закрывались при исключении чтения `version.properties` | `FMLModContainer.searchForVersionProperties` | Утечка хэндлов на каждый мод при битом архиве | `try/finally` для `ZipFile`, потока записи и `FileInputStream` |
| B9 | `ZipFile` закрывался только на успешном пути поиска языков | `LanguageRegistry.searchZipForLanguages` | Утечка хэндла при ошибке чтения локалей мода | `try/finally` с `zf.close()` |
| B10 | `mcmod.info` парсился с платформной кодировкой по умолчанию, ридер не закрывался; `parseModMetadataList` падал на `null`-списке при нестандартной форме JSON | `MetadataCollection.from` | Искажение не-ASCII описаний модов на системах с не-UTF-8 кодировкой по умолчанию; NPE на битом `mcmod.info` | Явный UTF-8, закрытие ридера в `finally`, проверка `modList != null` |
| B11 | `System.exit(1)` при несовпадении контрольной суммы бинарного патча убивал хост-процесс без стека | `ClassPatchManager.applyPatch` | Внезапное завершение JVM (в т.ч. встроенной в лаунчер) без диагностики | Та же severe-запись в лог + `IllegalStateException` с ожидаемой/фактической контрольной суммой; поведение с `-Dfml.ignorePatchDiscrepancies` не изменено |
| B12 | Возможный NPE на `dispatcher` в обработчике ошибок; деление по модулю на пользовательский `fml.badPacketCounter=0`; `payload.array()` не работает для срезанных/прямых буферов и игнорирует `readerIndex` | `FMLProxyPacket.processPacket`, `toC17Packet`/`toS3FPacket` | Падение обработки пакета вместо отклонения handshake; ArithmeticException в пути диагностики утечек; неверные байты при пересылке пакета | Проверка `dispatcher != null`, guard `packetCountWarning > 0`, копирование читаемой области через `getBytes(readerIndex, ...)` |

## Проверено и сознательно не изменено

* **`System.exit` в `AccessTransformer.main` и `ibxm.Player.main`** — только standalone-инструменты запуска из командной строки, не библиотечный код.
* **`ServerLaunchWrapper` / `FMLCommonHandler.exitJava`** — точки входа приложения и штатный механизм отложенного останова сервера.
* **Пустые `catch` на `close()` в `finally` (`Configuration`)** — стандартная для Java 6 идиома; ошибка закрытия на результат не влияет.
* **Пропуск непарсимых значений в `Property.getIntList/getDoubleList/...`** — задокументированное поведение («значения, которые можно преобразовать»).
* **Реестры `GameData`/`OreDictionary`/`FluidRegistry` без синхронизации** — мутации происходят только в фазе загрузки модов (один поток по жизненному циклу FML); глобальная синхронизация API без нагрузочных тестов опаснее существующего поведения.
* **SHA-1 пины в `FMLSanityChecker`** — оставлены для совместимости с уже подписанными jar FML/Forge/Minecraft; SHA-256 API добавлено в v1 (`CertificateHelper.getSha256Fingerprint`), замена пинов возможна только с SHA-256-отпечатками исходных сертификатов.
* **Устаревшие зависимости `fml/jsons/1.7.10*.json` (netty 4.0.10, guava 15.0 и др.)** — обновление ломает бинарную совместимость с Minecraft 1.7.10; требуется отдельный стенд с JDK 8 и прогонами (см. `SECURITY.md`, S5).

## Версия

Релиз v2: внутренняя версия `ForgeVersion = 2.0.0.0`, тег и файлы — `v2`
(`Haswell-Forge-v2.jar`, `Haswell-Forge-v2-client.jar`, drop-in копия для
GravitLauncher `forge-1.7.10-10.13.4.1614-1.7.10-universal.jar`).

---

# Третий проход аудита (релиз v3)

Проверены зоны, не закрытые в первом и втором проходах: версионирование
зависимостей модов, кодек простых сообщений сети, оставшиеся потоки
ввода-вывода, проверка сертификатов при конструкциях модов, парсер
конфигов, реестры биомов и руд. Находки C1–C9 исправлены, компиляция
проверена автоматической сборкой релиза v3 в CI.

| # | Находка | Где | Риск | Решение |
|---|---|---|---|---|
| C1 | `FileInputStream` для каждого `.lang` в каталоге мода не закрывался (два потока на файл) | `LanguageRegistry.searchDirForLanguages` | Утечка дескрипторов на каждый языковой файл каталоговых модов | Закрытие обоих потоков в `finally` |
| C2 | `FileInputStream` для `level.dat`/`level.dat_old` не закрывался | `FMLClientHandler.tryLoadExistingWorld` | Утечка хэндла при каждой проверке сейва в списке миров | Хелпер `readCompressedQuietly` с закрытием в `finally` |
| C3 | `equals` бросал ClassCastException/NPE для чужих типов и null; `containsVersion` падал на null-метке; `compareTo` — на null-сравнимой версии у unbounded-объектов; `toString` мог упасть на null-полях | `DefaultArtifactVersion` | Падения при разрешении зависимостей модов на крайних входных данных (битые `mcmod.info`) | Instanceof/null-guard во всех четырёх методах |
| C4 | `getLowerBoundString()` падал на null нижней границе диапазона `(,1.0]`; `containsVersion`/`hasRestrictions`/`isUnboundedAbove` падали на null-списке ограничений после `cloneOf()` | `VersionRange` | NPE при разборе диапазонов вида `(,1.0]` и клонированных диапазонов | Null-guard во всех четырёх методах |
| C5 | Дискриминатор молча обрезался до byte (256 → 0), дубли регистраций перезаписывали друг друга; незарегистрированный класс кодировался дискриминатором 0 по умолчанию у Trove; пустой payload давал невнятный IndexOutOfBounds; Trove-карты не были потокобезопасны при регистрации во время работы сети | `FMLIndexedMessageToMessageCodec` | Тихая отправка пакетов не тому обработчику, порча протокола каналов модов | Проверка диапазона 0–255 и дублей (fail-fast при загрузке мода), явная ошибка для незарегистрированного класса и пустого payload, замена Trove-карт на `ConcurrentHashMap` |
| C6 | `getCodeSource()` без null-проверки; `null`-отпечаток добавлялся в `ImmutableList` (бросает NPE) | `FMLModContainer.constructMod` (проверка подписи мода) | Падение инициализации мода вместо штатной проверки подписи | Null-guard кодсорса; null-отпечатки пропускаются |
| C7 | Предупреждение о битой регистрации руды само падало с NPE, если активный мод не определён | `OreDictionary.registerOreImpl` | NPE маскировала исходную проблему регистрации | Null-safe имя активного мода (`<unknown>`) |
| C8 | `BiomeManager.BiomeType` отсутствовал в `EnumHelper.commonTypes`, а вызов передавал лишний параметр; `addEnum` возвращал `null`, и следующий `ret.ordinal()` падал с NPE — новые типы биомов вообще нельзя было создать | `EnumHelper`, `BiomeManager.BiomeType.getType`, `BiomeDictionary.Type.getType` | NPE у любого мода, регистрирующего собственный тип биома | Тип добавлен в `commonTypes`, вызов исправлен, добавлены null-guard с понятным `IllegalArgumentException` в обоих словарях биомов |
| C9 | Строка конфига, начинающаяся с `{`, `=` или `:` (битый/руками правленый файл), давала `StringIndexOutOfBoundsException` из `substring(-1, ...)` вместо диагностики с номером строки | `Configuration.load` | Криптичный краш загрузки конфига (файл уезжает в `.errored` без внятной причины) | Явный `RuntimeException` «Malformed config line 'file:line'» при `nameStart == -1` во всех четырёх ветках |

Проверено и сознательно не изменено в третьем проходе:

* **`SplashProgress`** — потоки уже закрываются через `IOUtils.closeQuietly` в `finally`.
* **`DimensionManager.registerProviderType` / `NetworkRegistry.registerChannel`** — дубли уже отклоняются явно (`false` / `RuntimeException`).
* **`Property.getInt()`/`getDouble()` без fallback** — парсинг дефолтного значения падает только при ошибке самого мода, задавшего строковый дефолт; это ответственность вызывающего кода.
* **`FluidRegistry.registerFluid`** — семантика альтернативных жидкостей с одним именем задокументирована; найденные краевые случаи требуют смены публичного поведения реестра.
* **Семантика `equals` у `DefaultArtifactVersion`** (основанная на `containsVersion`) сохранена — на неё опирается разрешение зависимостей; исправлены только падения на null/чужих типах (C3).
* **`EnumHelper` через `sun.reflect.ReflectionFactory`** — на современных JDK (21+) глубокая рефлексия может требовать `--add-opens`; клиентский Forge 1.7.10 целевой сборки — JDK 8, а для Java 27 в ядре HaswellCore вопрос решается на стороне ядра (см. `CORE-INTEGRATION.md`).

## Удалено по запросу (v4): автопроверка обновлений Forge

Полностью вырезана проверка обновлений Minecraft Forge:

* `ForgeVersion`: удалён сетевой код (URL promotions, таймауты, чтение и
  парсинг ответа, поток «Forge Version Check»); остались версия,
  enum `Status` и API-заготовки совместимости — `getStatus()` всегда
  `UP_TO_DATE`, `getTarget()` всегда `null`, `startVersionCheck()` —
  пустой `@Deprecated` stub.
* `ForgeModContainer`: удалены поле и свойство конфига
  `disableVersionCheck` (forge.cfg, категория general) и вызов проверки
  в `preInit`.
* `ForgeHooksClient.renderMainMenu`: уведомления о новой/бета-версии
  Forge больше не отрисовываются (метод оставлен пустым, на него
  ссылается патч `GuiMainMenu`).
* `assets/forge/lang/en_US.lang`: удалены строки
  `forge.configgui.disableVersionCheck[.tooltip]`.

Проверка обновлений отдельных модов через их `updateJSON` (FML
VersionChecker) этим изменением не затронута.

## Четвёртый аудит (D1–D10, v5)

| ID | Находка | Где | Риск | Решение |
|---|---|---|---|---|
| D1 | Чтение ZIP-записей Techne-модели через `ZipInputStream.available()`: размер `-1` -> `NegativeArraySizeException`; `available()` == 0 посреди записи -> обрезанные данные; `ParserConfigurationException` глотался («hush») | `TechneModel.loadTechneModel` | Падение/битая модель на части файлов; молча пустая модель | Читать запись целиком через `read(byte[])` в `ByteArrayOutputStream`, лимит 16 МиБ/запись; ошибка парсера -> `ModelFormatException` |
| D2 | OBJ-загрузчик: `null`-группа в списке после пустого файла; статические общие `Matcher` (непотокобезопасно); сырые `IndexOutOfBoundsException` на индексах граней; относительные (отрицательные) индексы OBJ отклонялись; 4-компонентные `v`/`vn` молча отбрасывались со сдвигом индексов; форматы `.5`, `1e3` отклонялись паттернами | `WavefrontObject`, `Face` | NPE при рендере; порча геометрии; падения на валидных OBJ | Null-guard группы; локальные matcher'ы; `resolveIndex` с относительными индексами и `ModelFormatException` с номером строки; поддержка `w` у вершин и научных/сокращённых чисел |
| D3 | Парсинг AccessTransformer: строка из одного токена -> `IndexOutOfBoundsException`; сплит по одиночному пробелу без `omitEmptyStrings` -> двойные пробелы/табы создавали правила с пустым именем класса | `AccessTransformer.processATFile` | Падение запуска или молча потерянное правило AT | `Splitter.onPattern("\\s+")` + проверка числа частей 2..3 с понятной ошибкой |
| D4 | SRG-remapper: пустые строки -> AIOOBE на `parts[0]`; укороченные строки -> AIOOBE в parse*; отсутствующий ресурс -> NPE; карты оставались `null` при IOException | `FMLDeobfuscatingRemapper` | Падение запуска на битом/неполном SRG | Единый `loadSrgData` с проверками длины и предупреждением; null-stream -> IOException с логом; карты инициализируются до чтения |
| D5 | Реестр сущностей: NPE в логах `validateAndClaimId` без активного мода; перегрузка с цветами яиц отбрасывала скомпенсированный id; `addSpawn`/`removeSpawn` по имени NPE на неизвестной сущности; голый `RuntimeException` без сообщения при дублирующем id жителя; NPE в `getVillageComponent` без обработчика | `EntityRegistry`, `VillagerRegistry` | Падения при регистрации вне контекста мода; рассинхрон id | Null-safe `activeModIdForLog`; использовать возвращаемый `realId`; guard'ы неизвестных имён/обработчиков; сообщения в исключениях |
| D6 | ChunkManager: `tickets.get(world)` NPE до загрузки мира (`requestTicket`, `releaseTicket`, `forceChunk` и др.); `forcedChunks.get(...)` NPE в `forceChunk`/`unforceChunk`; непроверенный ordinal типа тикета из `forcedchunks.dat` -> AIOOBE при загрузке мира | `ForgeChunkManager` | Падение при запросе тикета до загрузки мира; падение загрузки мира на повреждённом сейве | `getTickets(world)` создаёт запись по требованию; null-guard'ы `forcedChunks`; валидация ordinal с предупреждением и пропуском тикета |
| D7 | `ZipperUtil.zip`: `res.close()` в `finally` -> NPE, маскирующий исходную ошибку; `listFiles()` мог вернуть `null` | `ZipperUtil` | Потеря исходной ошибки; утечка потока | Закрывать `zout`/`out` null-safe в finally; пропускать непрочитаемые каталоги с предупреждением |
| D8 | SimpleNetwork: пара «установить атрибут цели + записать» неатомарна между потоками — пакет мог уйти не тому игроку/в не то измерение; один класс обработчика на два сообщения -> «Duplicate handler name» от Netty | `SimpleNetworkWrapper` | Сообщение чужому получателю; падение регистрации обработчика | Синхронизация set+write на карте каналов; имя обработчика `класс#дискриминатор` |
| D9 | Off-by-one в `GuiModList.selectModIndex`: `var1<=mods.size()` -> `mods.get(size)` | `GuiModList` | `IndexOutOfBoundsException` в GUI списка модов | Условие `var1<mods.size()` |
| D10 | `ModClassLoader.addModAPITransformer` брал последний трансформер из списка как ModAPITransformer | `ModClassLoader` | `ClassCastException` или инициализация чужого трансформера при повторной регистрации | Искать по `instanceof`, иначе `LoaderException` |

### Проверено в этом проходе, сознательно не изменено

* `ComparableVersion` — BigInteger-токены (переполнения нет), консистентные
  `equals`/`hashCode` по канонической форме.
* `EventBus`/`ListenerList` — снимок массива слушателей в `post()` защищает
  от регистраций во время диспетчеризации; `rebuild`-флаг корректен.
* `Loader.computeDependencies` — Guava-сплиттеры и проверки частей на месте.
* Пустые `catch` в переносе ресурсов (`close()` в finally) и предзагрузке
  классов — идиома, ошибок не маскирует (проверено по местам).
* `GuiConfigEntries` — парсинг чисел в GUI защищён try/catch и валидаторами.
* `DefaultArtifactVersion.equals` на основе диапазона/range-семантики —
  несущая конструкция проверки зависимостей; менять без полного аудита
  потребителей рискованно, оставлено как есть.

## Пятый аудит (E1–E12, v6)

| ID | Находка | Где | Риск | Решение |
|---|---|---|---|---|
| E1 | Нарушение контракта `equals`/`hashCode`: `equals` игнорирует количество, а `hashCode` его учитывал — равные стеки не находились в HashMap/HashSet | `FluidStack.hashCode` | Тихие потери в хеш-коллекциях жидкостей | Убрать `amount` из `hashCode` |
| E2 | `ChestGenHooks.getCount`: максимум был исключительным (off-by-one против контракта и ванильных эквивалентов — лута меньше ваниллы); `getOneItem` падал NPE при пустом пуле вопреки контракту «или null»; `removeItem` не защищён от null-записи | `ChestGenHooks` | Недополучение лута; NPE в публичном API | Включительный максимум (`+1`); null-check в `getOneItem`; guard в `removeItem` |
| E3 | `ReflectionHelper`: `UnableToFindFieldException` оборачивался в `UnableToAccessFieldException` (специфичные catch в `ObfuscationReflectionHelper` были мертвы); поиск поля/метода не шёл по суперклассам; исключения без сообщений | `ReflectionHelper` | Моды не могли отличить «нет поля» от «нет доступа»; падения на полях суперклассов | Пробрасывать `UnableToFindFieldException` как есть; поиск по иерархии; сообщения в исключениях |
| E4 | `MetadataCollection`: null-элементы `modList` -> NPE в `parseModMetadataList`; `getMetadataForId` с `extraData == null` -> NPE (Loader передаёт null для MCP) | `MetadataCollection` | Падение на битом mcmod.info | Пропуск null-записей; null-guard `extraData` |
| E5 | `LoadController`: при исключении из обработчика мода `activeContainer` и ThreadContext «mod» не сбрасывались | `LoadController.sendEventToModContainer` | Устаревший активный мод после падения обработчика | Сброс в `finally` |
| E6 | Handshake-состояния делали слепые касты входящих сообщений: неожиданный тип (в т.ч. HandshakeReset посреди рукопожатия) -> ClassCastException и обрыв | `FMLHandshakeClientState`, `FMLHandshakeServerState` | Обрыв соединения мусором вместо понятного reject | `instanceof`-guard'ы: reset -> `revertToFrozen`+HELLO, прочее -> `rejectHandshake`+ERROR |
| E7 | Проверка дублей каналов всегда была false: `channels.containsKey(name)` на `EnumMap<Side,...>` с ключом-строкой | `NetworkRegistry.newChannel` (обе перегрузки) | Повторная регистрация канала молча перезаписывала существующий | Проверять пер-сторонние карты; разные сообщения для дублей и зарезервированных имён |
| E8 | `IMCMessage.getMessageType()` и `is*Message()` падали NPE при null-значении | `FMLInterModComms` | Падение получателя IMC на пустом сообщении | Null-safe через `instanceof`, `getMessageType` -> null |
| E9 | `DirectoryDiscoverer`: `listFiles()` == null -> NPE в сортировке; потоки mcmod.info и классов не закрывались при ошибках | `DirectoryDiscoverer` | Падение обнаружения модов; утечки файловых дескрипторов | Null-guard с предупреждением; закрытие в `finally` |
| E10 | `AdvancedModelLoader`: суффикс чувствителен к регистру (`MODEL.OBJ` не находился); повторная регистрация обработчика молча затирала предыдущий | `AdvancedModelLoader` | «Неподдерживаемый» формат на валидных файлах | Нормализация суффикса к нижнему регистру (Locale.ENGLISH) при регистрации и поиске; предупреждение при замене |
| E11 | `ProxyInjector`: в лог об ошибке первым аргументом попадала карта аннотации вместо класса; `getAnnotationsFor` мог вернуть null -> NPE | `ProxyInjector` | Вводящее в заблуждение сообщение; падение инжекции прокси | Правильные аргументы лога; null-guard набора целей |
| E12 | `waitForPlayClient`: InterruptedException глотался без восстановления флага прерывания | `FMLClientHandler` | Потеря сигнала прерывания у вызывающих | `Thread.currentThread().interrupt()` в catch |

### Проверено в этом проходе, сознательно не изменено

* `FMLCommonHandler.raiseException`/`callForgeMethod` — разыменований
  активного контейнера нет, поведение корректно.
* `NetworkDispatcher`/`FMLHandshakeCodec` — дискриминаторы и маршрутизация
  в порядке; хрупкими были только касты в состояниях (E6).
* `ASMDataTable.getAnnotationsFor` кэширует разобранные данные при первом
  обращении — в штатном потоке загрузки все данные уже на месте к этому
  моменту; инвалидация не требуется.
* `JarDiscoverer` — внешнее перехватывание с логом «will be ignored» плюс
  закрытие jar в `finally` делают обработку повреждённых jar устойчивой.
* `ProxyInjector` — проверка `target == null` после `getDeclaredField`
  недостижима, но общий catch оборачивает в `LoaderException` с причиной —
  приемлемо.

## Шестой аудит (v7): F1–F7

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| F1 | `EntityJoinWorldEvent` публикуется в `spawnEntityInWorld` до добавления сущности в чанк; обработчик, сам добавивший сущность (вызов `addEntityToWorld`/`spawnEntityInWorld`), приводил к повторной регистрации: сущность дважды в чанке и в `loadedEntityList` (аналог открытого issue #7519 у MinecraftForge) | `patches/minecraft/net/minecraft/world/World.java.patch` (`spawnEntityInWorld`, `addEntityToWorld`, загрузка сущностей чанка) | Дубль сущности в мире, двойное обновление; у дропа — дюп предметов | После события повторно проверять `addedToChunk` (`field_98038_p`) в `spawnEntityInWorld`; contains-guard'ы перед `loadedEntityList.add` в остальных точках; заголовки ханков патча пересчитаны |
| F2 | Ошибки чтения/записи конфигов: `printStackTrace()` вместо лога, пустые catch при закрытии потоков (аналог #9444/#7963) | `Configuration.load()/save()` | Тихая потеря конфига: изменения не сохранялись, в логе ничего нет | `FMLLog.log(Level.SEVERE, e, ...)` при загрузке/сохранении; warning при неудачном закрытии |
| F3 | `ModIdData.toBytes` писал `blockSubstitutions.size()` второй раз вместо `itemSubstitutions.size()` | `FMLHandshakeMessage.ModIdData` | При разных размерах множеств клиент читал неверное число item-substitutions — рассинхронизация handshake-пакета | Писать `itemSubstitutions.size()` |
| F4 | `NetworkModHolder.check` разыменовывал `checker`; `acceptVersion(null)` падал NPE в `DefaultArtifactVersion` | `NetworkModHolder` | NPE при проверке модлиста (holder без чекера; null-версия от удалённой стороны) | Null-guard чекера (warning + accept) и null-guard версии (reject) |
| F5 | `ASMModParser.isBaseMod` и `toString` разыменовывали `asmSuperType`, который бывает null (пустой superClass в ASM сихронизации) | `ASMModParser` | NPE при обнаружении интерфейсов/классов без суперкласса | Null-guard в `isBaseMod` (false) и тернарная подстановка в `toString` |
| F6 | `ASMEventHandler`: ThreadContext «mod» не очищался при исключении обработчика; кэш врапперов — несинхронизированный `HashMap` | `ASMEventHandler.invoke/createWrapper` | Устаревший мод в логах после падения; гонка при регистрации обработчиков с разных потоков | Очистка контекста в `finally`; `Collections.synchronizedMap` для кэша |
| F7 | В `ModMetadata` не было поля лицензии (аналог PR #10633/#10627 у MinecraftForge) | `ModMetadata`, `GuiModList` | Моды не могли указать лицензию в mcmod.info | Добавлено поле `license` (Gson по имени поля) и строка «License: …» в GUI списка модов при непустом значении |

### Проверено в этом проходе, сознательно не изменено

* `ModCandidate.addClassEntry` — имя со слешами в `foundClasses` до нормализации совместимо с последующими проверками; null-`table` в штатном потоке discovery невозможен.
* `TracingPrintStream` переопределяет только `println(Object/String)` — остальные перегрузки `PrintStream` в рантайме не используются трассировкой FML.
* `SimpleChannelHandlerWrapper.exceptionCaught` логирует исключение и делегирует в `super` — поведение корректно.
* `Event.setResult` не проверяет `hasResult()` перед записью — сложившийся контракт API; ужесточение сломает моды.

## Седьмой аудит (v8): G1–G14

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| G1 | `addClassEntry` добавлял имя класса в `foundClasses` в слеш-форме (из zip) до замены `/` на `.` | `ModCandidate`; потребитель — `FMLModContainer.clearNegativeCacheFor` | Очистка negative-кэша не срабатывала для jar-модов: классы могли остаться «не найденными» | Нормализация слешей до добавления в множество; guard от null-таблицы |
| G2 | `sortFileList`: `listFiles()` возвращает null для отсутствующего каталога → NPE в `Arrays.sort` | `FileListHelper` (вызовы из `ModDiscoverer`, `CoreModManager`) | Падение загрузки при отсутствующем каталоге mods | Null → пустой массив |
| G3 | `parseListFile`: null-поля JSON и записи с <3 частей → NPE/ArrayIndexOutOfBounds на старте | `ModListHelper` | Краш запуска битым файлом списка модов | Проверки полей и длины записи; пропуск с логом |
| G4 | `equals` на базе `containsVersion`, но `hashCode` — identity от Object | `DefaultArtifactVersion`; используется в HashSet'ах требований | Равные версии не дедуплицировались, `contains` промахивался мимо равных объектов | `hashCode` по метке (equals требует равных меток) |
| G5 | `getFluidID(Fluid/String)` анбоксил null → NPE для незарегистрированной или альтернативной жидкости | `FluidRegistry` | NPE у мода при запросе ID «чужой» жидкости с тем же именем | Возвращать −1 при отсутствии |
| G6 | `unregisterDimension` не сбрасывал бит в `dimensionMap` | `DimensionManager` | Утечка ID: `getNextFreeDimId` никогда не переиспользовал освобождённые ID | `dimensionMap.clear(id)` |
| G7 | Сообщение об ошибке в catch строилось повторным разыменованием провайдера | `DimensionManager.createProviderFor` | Исходное исключение маскировалось новым NPE/IllegalArgument | Безопасное построение сообщения («unknown») |
| G8 | Предикат разыменовывал `container.getSource()` (у `DummyModContainer` — null) | `ASMDataTable` | NPE при построении карты аннотаций для всех контейнеров | Null-safe сравнение |
| G9 | `getIntList`/`getDoubleList` молча отбрасывали битые значения; catch вокруг `Boolean.parseBoolean` мёртв | `Property` | Тихая потеря данных конфига без следа в логе | Предупреждение в лог по каждому пропущенному значению; мёртвый catch убран |
| G10 | `static SIDE = side().name()` — NPE при загрузке класса до настройки стороны; `((String[])value)[1]` без проверки длины | `SideTransformer` | `ExceptionInInitializerError` при раннем использовании; AIOOBE на битых аннотациях | Ленивое определение стороны в `transform`; проверка длины |
| G11 | Поток `fmlversion.properties` не закрывался | `FMLInjectionData.build` | Утечка файлового дескриптора при старте | Закрытие в `finally` |
| G12 | `getContentDump` индексировал буфер абсолютными индексами, игнорируя `readerIndex` | `ByteBufUtils` | Неверный дамп или IndexOutOfBounds при диагностике сети | Индексация от `readerIndex` |
| G13 | Временный бэкап jar удалялся даже при ошибке обработки | `MarkerTransformer.main` (dev-инструмент) | Исходный jar терялся при сбое обработки | Удалять бэкап только при успехе; при ошибке сообщать путь к бэкапу |
| G14 | Ошибки сохранения из GUI — только `printStackTrace`; в двух местах дублировался `FMLLog.severe` без исключения | `GuiConfig`, `GuiEditArray`, `GuiConfigEntries`, `GuiEditArrayEntries` | Пользователь GUI не видел сбоя сохранения; шум в stderr | Единый `FMLLog.log(Level.ERROR, e, ...)` |

### Проверено в этом проходе, сознательно не изменено

* `CoreModManager.handleCascadingTweak` не использует переданный `JarFile` — параметр мёртв, но безвреден.
* `EventSubscriptionTransformer`: молчаливый пропуск при `ClassNotFoundException` родителя — осознанное поведение (шум при рекурсивной загрузке).
* `NetworkDispatcher`/`FMLHandshakeCodec` — маршрутизация и состояния в порядке (E6/F3).
* Пустые catch при закрытии потоков в `Loader` находятся в `finally` после уже залогированной основной ошибки — приемлемо.
* `FMLRelaunchLog.configureLogging` теоретически может вызваться до установки стороны; на практике сторона выставляется раньше первого лога.

## Восьмой аудит (v9): H1–H9

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| H1 | Инвертированный тернарник: `hasTE ? null : getCompoundTag(...)` | `BlockSnapshot.readFromNBT` | NBT тайл-сущности всегда терялся при сериализации снимка блока (write пишет hasTE=true и сам compound) | `hasTE ? getCompoundTag("tileEntity") : null` |
| H2 | `getBlockMetadata(x & 15, y, z & 15)` — поиск меты в чанке 0..15 вместо фактического | `BlockSnapshot.restore/restoreToLocation` | Неверное сравнение меты вне диапазона 0..15 (и для отрицательных координат): лишний или пропущенный restore | Передавать сырые x/z (маскирование внутри чанка делает сам World) |
| H3 | При полном опустошении танка `fluid` выставлялся в null до публикации события | `FluidTank.drain` | `FluidDrainingEvent` приходил обработчикам с null-жидкостью | В событие передаётся вытекающий стек (копия дренированного) |
| H4 | Разыменование цепочки `playerNetServerHandler.netManager.channel()` без null-проверок; REPLY при null-диспетчере падал в Guava NPE | `FMLOutboundHandler` (PLAYER/ALL/DIMENSION/ALLAROUNDPOINT/TOSERVER/REPLY) | NPE посреди рассылки при fake-игроках и отключающихся клиентах (комментарий «skip fake players» не покрывал null-канал) | Единый `dispatcherFor` с полной null-цепочкой; для REPLY — понятный `IllegalStateException` |
| H5 | `MINECRAFT_PLAYER` не сбрасывался в `unloadWorld` | `FakePlayerFactory` | После выгрузки мира возвращался фейковый игрок из мёртвого мира | Сброс поля при совпадении мира |
| H6 | Рекурсивный обход всех подкаталогов без защиты от циклов | `DirectoryDiscoverer.exploreFileSystem` | Symlink-цикл → `StackOverflowError` при обнаружении модов | Множество посещённых канонических путей; повторные пропускаются с предупреждением |
| H7 | Битые ссылки зависимостей (`""`, `"@"`, `"a@b@c"`) уходили в `VersionParser` и падали голым `RuntimeException` мимо обработки parseFailure | `Loader.computeDependencies` | Двусмысленный краш вместо `LoaderException` с текстом «Unable to parse dependency string» | Предварительная проверка формы ссылки до парсинга |
| H8 | mcmod.info с JSON `null` → `gson.fromJson` возвращает null → NPE | `MetadataCollection.from` | Краш discovery вместо пустой коллекции метаданных | Null-check распарсенной коллекции → пустая коллекция |
| H9 | Остатки голого `printStackTrace` в runtime-путях | `GuiSelectString`, `EventSubscriptionTransformer`, `FMLDeobfuscatingRemapper`, `DimensionManager.unloadWorlds`, `FMLLaunchHandler` (дубль к уже залогированной ошибке), `ClientCommandHandler` | Ошибки тонули в stderr без контекста; в одном случае дублировались | Единообразное `FMLLog`/`FMLRelaunchLog` с контекстом; дубль убран |

### Проверено в этом проходе, сознательно не изменено

* `FMLSanityChecker` — разбор jar-URL (`substring(5)` под `file:` в path) корректен.
* `SplashProgress` — `images[0]` и `% getFrames()` недостижимы при успешной загрузке текстуры; остальные `printStackTrace` там ведут в `RuntimeException`.
* `ServerLaunchWrapper` — `System.err` уместен до инициализации логгера.
* `ForgeHooks.onPlayerBlockPlace` — `blockSnapshots.get(0)` под guard'ом `size() == 1`.
* `ModDiscoverer.identifyMods` — `findMods` у JAR/DIR discoverer'ов никогда не возвращает null.

## Девятый аудит (v10): I1–I5

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| I1 | Парсер аргументов использовал возвращаемое значение `Map.put` как «ожидающий флаг»: при встрече флага с уже ожидающим флагом новый флаг терялся (`put` возвращал null, а следующее значение становилось standalone); дубль ключа ломал парсинг | `FMLTweaker.acceptOptions` | Аргументы вида `--width --height 1080`: `--height` терялся, `1080` уходил в standalone; завершающий флаг без значения не попадал в `launchArgs` вовсе | Ожидающий флаг закрывается пустой строкой, новый флаг обрабатывается заново; хвост после цикла сбрасывается в `launchArgs` |
| I2 | `setResult` разыменовывал `result` без проверки (в отличие от `getResult`) | `StartupQuery` | Ответ на notify-запрос (`result == null`) из GUI/server-обработчика → NPE вместо игнорирования | Null-check в `setResult` по образцу `getResult` |
| I3 | `getSidedDelegate().haltGame(...)` и `sidedDelegate.serverStopped()` без null-проверок | `FMLCommonHandler.raiseException`, `handleServerStopped` | NPE маскировала исходную ошибку при вызове до `beginLoading` / при сбое инициализации стороны | Guard'ы: в `raiseException` при отсутствии делегата — severe-лог и проброс исходной ошибки в `RuntimeException` |
| I4 | `dispatcher.completeHandshake(...)` без проверки на null | `HandshakeCompletionHandler.channelRead0` | Случайный/повторный CompleteHandshake → NPE в netty-канале | Null-guard диспетчера с предупреждением в лог |
| I5 | `StatList.objectUseStats[Item.getIdFromItem(...)]` без проверки границ; `isToolEffective(null, ...)` — NPE; `URI.create(url)` бросал `IllegalArgumentException` на невалидных символах ссылки в чате | `ForgeHooks.onPlaceItemIntoWorld`, `isToolEffective`, `newChatWithLinks` | AIOOBE при ID предмета ≥ 32000 и NPE при null-записи статистики; NPE публичного API; краш обработки чата сообщением с URL вида `http://site/{x}` | Bounds/null-guard'ы; try/catch вокруг `URI.create` с трактовкой как обычный текст |

### Проверено в этом проходе, сознательно не изменено

* `FMLCommonHandler.computeBranding` — `brandingsNoMC` является subList-view от ImmutableList, но список неизменяем, а наружу отдаётся только `ImmutableList.copyOf` — безопасно.
* `FMLCommonHandler.callForgeMethod` ловит только `Exception` — `Error` (LinkageError/OOM) намеренно не глотаются.
* `ListenerList.unregisterAll`/`clearBusID` — итерация immutable-снапшота `allLists` без лока безопасна; размеры массивов согласованы через `EventBus` → `ListenerList.resize`.
* `FMLModContainer.searchForVersionProperties` — catch-all с `Throwables.propagateIfPossible` корректен: IOException логируется и возвращает null.
* Остальные делегирующие методы `FMLCommonHandler` (`getSide`, `getSavesDirectory` и т.п.) вызываются только после `beginLoading` — массовые guard'ы не добавлены; точечно закрыты пути crash-reporting/остановки.

## Десятый аудит (v11): J1–J6

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| J1 | Запятые вместо точек в именах классов прелоада (`net.minecraft.client.particle,EffectRenderer$1..4`); пустой catch глотал ClassNotFoundException молча | `MinecraftForge.initialize` | Классы crash-report частиц никогда не прелоадились; опечатки в списке были невидимы | Исправлены имена; ошибки прелоада логируются на TRACE |
| J2 | Паттерн `(.+).(zip|jar)$` — неэкранированная точка: матчил `foojar`, `modzjar`; регистр не учитывался | `ModDiscoverer.zipJar` | Файлы `*jar`/`*zip` без расширения пробовались как моды; `.JAR` игнорировался | `(?i)(.+)\.(zip|jar)$` |
| J3 | `getLocalGuiContainer` разыменовывал handler без null-check (в отличие от серверного пути); `openGui` строил лог через `mc.getModId()` при mc == null; `newChannel(null, ...)` умирал NPE внутри ConcurrentHashMap | `NetworkRegistry`, `FMLNetworkHandler.openGui` | NPE при открытии GUI мода без GUI-handler'а и при неизвестном mod-объекте; невнятная ошибка при null-имени/контейнере канала | Null-guard'ы по образцу серверного пути; явные проверки имени и контейнера в обоих `newChannel` |
| J4 | `runtimeDisableMod` на неизвестном modId → NPE в `mc.canBeDisabled()`; `LoadController.disableMod` постил `FMLModDisabledEvent` в possibly-null bus | `Loader`, `LoadController` | NPE публичного API вместо предупреждения; риск NPE при отключении неактивного мода | Guard неизвестного мода с warning и ранним выходом; `bus != null` guard |
| J5 | Парсинг недоверенного JSON пинга сервера (`modinfo`) без проверок: отсутствующие `type`/`modList`/`modid`/`version`, не-объект `modinfo`, null MOTD в `fixDescription`; `playClientBlock` мог быть null к моменту `waitForPlayClient` | `FMLClientHandler.captureAdditionalData`, `bindServerListData`, `fixDescription`, поле `playClientBlock` | Рог-сервер крашил экран списка серверов (NPE/ClassCast) обычным пингом; NPE вместо таймаута при ожидании play-клиента | Проверки `has`/`isJsonObject`/`isJsonPrimitive` с фолбэками (тип UNKNOWN, пустой modList, пропуск битых записей); null-guard MOTD; latch инициализируется при объявлении |
| J6 | `GuiUtils.getColorCode` индексировал массив по `indexOf(c)`: неизвестный символ → indexOf = −1 → AIOOBE; пустое валидное значение в ChatColorEntry → StringIndexOutOfBounds на `charAt(0)` | `GuiUtils.getColorCode`, `GuiConfigEntries.ChatColorEntry.drawEntry` | Краш config GUI при отрисовке записи с именованными (не hex) или пустыми validValues | Фолбэк на белый при неизвестном коде; guard пустого значения перед charAt |

### Проверено в этом проходе, сознательно не изменено

* `AccessTransformer.main`/`MarkerTransformer.main` — `printStackTrace` в standalone CLI-тулах уместен (не runtime-пути).
* `EventBus` — регистрация/пост апстримно корректны (лог + проброс из post; только лог при ошибке регистрации хендлера).
* `TerminalTransformer`/`ItemStackTransformer` — переписывание System.exit/Runtime.exit/halt и GETFIELD→getItem() корректны.
* `AsynchronousExecutor` — конкурентная логика опирается на контракт «synchronous-методы только с main thread»; правок не вносилось.
* `FMLServerHandler.queryUser` — busy-wait по `pendingCommandList` является апстримным ограничением vanilla 1.7.10.
* `FMLClientHandler.detectOptifine` — ошибки глотаются в `optifineContainer = null` по замыслу (совместимость опциональна).
* `Loader` — пустые catch при закрытии reader/writer в `runtimeDisableMod` находятся в finally, принято ранее.

## Локализация (v12)

Русская локализация дополнена до полного паритета с английским оригиналом:

| # | Файл | Что сделано |
|---|---|---|
| L1 | `assets/forge/lang/ru_RU.lang` | Переведены все 51 ключ (было 5): config GUI Forge, команда /forge, служебные строки. Ключи `forge.update.*` переведены для паритета, хотя проверка обновлений удалена в v4 и строки не используются. Две апстримные строки слегка причесаны (порядок слов в «Отслеживание Tile Entity…», точность в предупреждении о текстуре) |
| L2 | `assets/fml/lang/ru_RU.lang` | Создан новый файл: переведены все 81 ключ `fml.config.sample.*` и `fml.configgui.*` (раньше существовал только en_US; русский интерфейс FML полностью показывался по-английски) |

Плейсхолдеры `%s`/`%d`, §-коды и буквальные `\n` в длинной подсказке `imAString` сохранены как в оригинале; паритет ключей ru_RU ↔ en_US и плейсхолдеров проверен скриптом (51/51 и 81/81, порядок ключей совпадает).

## Одиннадцатый аудит (v13): K1–K6

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| K1 | `addJar` разыменовывал манифест без null-check; `ModAPITransformer.transform` не проверял `basicClass == null` (в отличие от соседних трансформеров) | `ModAccessTransformer`, `ModAPITransformer` | NPE на jar без манифеста (публичный API) / при null-байтах класса с optional-записями | Null-guard'ы манифеста и basicClass |
| K2 | Счётчик уникальных имён ASM-обёрток `IDs++` — неатомарный инкремент статического int; `createWrapper` — check-then-act на синхронизированной карте | `ASMEventHandler` | При параллельной регистрации хендлеров с разных шин возможны дубли имён сгенерированных классов → LinkageError при defineClass | `AtomicInteger` для счётчика: имена всегда уникальны, остаточная гонка кэша безвредна (лишний класс просто не используется) |
| K3 | `getAnnotationsFor` возвращал null для контейнера, которого нет в лениво построенном кэше (не добавлен через addContainer или добавлен после первого вызова) | `ASMDataTable` | NPE у вызывающих (ProxyInjector, NetworkModHolder, FMLModContainer) вместо пустой таблицы аннотаций | Возврат пустого `ImmutableSetMultimap` вместо null, как у `getAll` |
| K4 | Последние runtime-`printStackTrace` вне CLI-тулов: инициализация рефлексии EnumHelper, добавление enum-константы, асинхронная загрузка чанка | `EnumHelper`, `ChunkIOProvider.callStage1` | Ошибки тонули в stderr без контекста и не попадали в лог FML | `FMLLog.log(Level.ERROR, e, ...)` с контекстом (EnumHelper-операция, координаты чанка) |
| K5 | Сентинел `NULL_EMPTYCONTAINER` (образец пустого ведра) утекал наружу: контейнеры, зарегистрированные вообще без empty-пары, при дренировании возвращали бесплатное ведро; `isBucket` считал их ведрами | `FluidContainerRegistry.drainFluidContainer`, `isBucket` | Дублирование предметов: ведро из любого «полного» контейнера без пары; неверный isBucket для таких контейнеров | Проверки `emptyContainer != NULL_EMPTYCONTAINER` (по образцу уже существующей проверки в registerFluidContainer) |
| K6 | Имена из сохранённого мира использовались без проверок формы: пустой ключ → StringIndexOutOfBounds на `charAt(0)`; имя без `:` → `substring(1, -1)` | `GameData.injectData`, `GameData` (modsMissing) | Краш загрузки мира с повреждёнными или руками правленными FML-данными вместо пропуска битой записи | Guard'ы `isEmpty` и `colonIdx > 1` |

### Проверено в этом проходе, сознательно не изменено

* `CoreModManager` — вызывающий `addJar` уже проверяет `getManifest() != null`; guard в самом `addJar` добавлен как защита публичного API.
* `ASMEventHandler.invoke` — ThreadContext put/remove симметричны (фикс F6).
* `ASMDataTable.getAll`/`getCandidatesFor` — `HashMultimap.get` не возвращает null.
* `DeobfuscationTransformer`, `TerminalTransformer`, `ItemStackTransformer` — null-байты и переписывания корректны.
* `LZMAInputSupplier` — тонкая обёртка, поток принадлежит вызывающему.
* Прочие `substring`/`charAt` в `GameData` — имена строятся внутри GameData (префикс + modid + `:`), форма гарантирована конструкцией; внешние данные идут только через dataList.

## Версии модов с префиксом v (v14)

Многие моды указывают версию с ведущей `v` («v1.2.3», «v0», «V2.0»). В Maven-стиле парсинга FML такая версия токенизировалась как строка `v` + числа и сравнивалась меньше любой числовой версии: зависимость вида `modid@[1.0,2.0)` не удовлетворялась модом с версией `v1.5`, а проверка модов при handshake отклоняла соединение.

`ComparableVersion.parseVersion` теперь срезает ведущую `v`/`V`, если следом идёт цифра, до токенизации. Точка нормализации одна: все пути чисел версий (метаданные мода через FMLModContainer/DummyModContainer, границы диапазонов VersionRange, версии из handshake в NetworkModHolder, версии ModAPI) идут через `DefaultArtifactVersion(String)` → `ComparableVersion`. Метки в конструкторах с диапазоном — это modid'ы, они не трогаются (мод с id вида `v2` не пострадает); отображаемая в GUI версия мода (`mc.getVersion()`) также не меняется — нормализуется только сравнение.

## Двенадцатый аудит (v15): M1–M10

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| M1 | `testMessageValidity` читал `payload.getByte(0)` до проверки длины (`getByte(0) == 0 && readableBytes() > 2`) | `FMLRuntimeCodec` | Пустой payload от битого или чужого канала ронял проверку исключением индекса буфера вместо штатного пути диагностики | Проверка длины первой: `readableBytes() > 2 && getByte(0) == 0` |
| M2 | Поток разбора класса не закрывался: `ASMModParser` читал stream до конца, но не закрывал его | `ASMModParser` (вызывающие — `JarDiscoverer`/`DirectoryDiscoverer`) | Утечка входного потока на каждую `.class`-запись jar при discovery (для каталогов частично спасало закрытие в `finally` вызывающего) | Закрытие stream в `finally` конструктора (ошибка закрытия игнорируется — поток уже полностью потреблён) |
| M3 | `generatePacketFrom` не восстанавливал исходящий атрибут канала при исключении кодека | `FMLEmbeddedChannel` | После сбоя кодирования атрибут канала оставался `NOWHERE`: последующие пакеты этого канала молча терялись | `try/finally` с восстановлением исходного target на всех путях |
| M4 | `getOres(отрицательный id)` индексировал `idToName.get(-1)` | `OreDictionary` | `-1` — штатный сентинел `getOreID(ItemStack)` («не найден»); вызов `getOres(-1)` падал ArrayIndexOutOfBounds вместо пустого списка | Guard `id < 0` → `EMPTY_LIST` |
| M5 | `itemMatches` при двух null-стеках не попадал в условие «ровно один null» и разыменовывал null ниже | `OreDictionary` | NPE при пустом слоте и null-элементе списка в рецептах | Null-обработка в начале: совпадение только при обоих null, ровно один null — несовпадение |
| M6 | `configureLogging` разыменовывал `side.name()` без проверки | `FMLRelaunchLog` | Лог до выставления стороны (теоретический ранний путь, отмеченный ещё в аудите G) ронял инициализацию логгера NPE | Подпись стороны `"unknown"` при `side == null` |
| M7 | Все методы `log` делали `String.format` без защиты | `FMLRelaunchLog` | Битый формат (`%` без аргумента, несовпадение типов) в сообщении мода крашил сам логгер вместо записи в лог | Общий `safeFormat`: при `RuntimeException` возвращается исходная формат-строка |
| M8 | Кэш имён: обычный `HashMap`; `load()` заменял ссылку на карту от Gson; `save()` стартовал отдельный поток на каждое изменение со снимком содержимого на момент вызова | `UsernameCache` | Кэш пишется при логине, читается публичным API с произвольных потоков модов и сериализуется отдельным потоком: гонки могли терять записи и ронять сериализацию, а пачка логинов плодила потоки, писавшие устаревшие снимки друг поверх друга | `ConcurrentHashMap` (поле final), `load()` вливает распарсенное в живую карту, сохранение коалесцировано: один поток с флагом повторной записи актуальным содержимом |
| M9 | `encode()` не освобождал scratch-`ByteBuf` после `buffer.copy()`; разыменовывал трекер входящего пакета без проверки | `FMLIndexedMessageToMessageCodec` | Утечка буфера на каждое исходящее сообщение (давление на аллокатор/пул); NPE при отсутствующем трекере | `try/finally` с `release()` исходного буфера на всех путях (пакет владеет копией); null-guard трекера |
| M10 | Внутренний catch логировал `LoaderException` и перезабрасывал его, но внешний `catch (Exception)` глотал исключение и возвращал частично собранные моды | `JarDiscoverer` | Битый jar молча отдавал моды, распарсенные до битой записи, с двойным логом; `ModDiscoverer` не мог отбросить источник целиком (как для каталогового пути) | Отдельный `catch (LoaderException)` с rethrow до общего catch: `ModDiscoverer` логирует и игнорирует кандидат целиком |

### Проверено в этом проходе, сознательно не изменено

* `NetworkDispatcher`/`FMLHandshakeCodec` — маршрутизация handshake, состояния соединения и регистрация дискриминаторов прочитаны заново; локальных безопасных правок не потребовалось (фикс M9 сделан в общем кодеке).
* `FMLIndexedMessageToMessageCodec.decode` — `clazz.newInstance()` оставлен: зарегистрированные сообщения FML по контракту имеют публичный конструктор без аргументов, а `decode` уже объявлен с `throws Exception`; переход на `getDeclaredConstructor()` поведения не меняет.
* `MetadataCollection.from` сам закрывает ридер в `finally` — там чисто (проверено; аудит H8).
* `DirectoryDiscoverer` уже закрывал `FileInputStream` в `finally` — новое закрытие в `ASMModParser` (M2) даёт безвредное двойное закрытие.
* `Event`/`FMLRemappingAdapter` прочитаны в этом проходе, правок не потребовали.

## Тринадцатый аудит (v16): N1–N10

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| N1 | Ошибки сохранения/загрузки extended entity properties логировались `severe` без исключения, стектрейс уходил голым `printStackTrace` в stderr | `Entity.java.patch` (`writeEntityToNBT`/`readEntityFromNBT`) | Дублирование в stderr вне единого формата лога FML, стектрейс без привязки к идентификатору свойства в логе | Один вызов `FMLLog.log(Level.ERROR, t, ...)` вместо пары severe+printStackTrace (строки патча заменены один-к-одному, `Level` записан полным именем — импорта в патче нет; заголовки ханков не изменились) |
| N2 | Конструктор `Configuration`: при ошибке загрузки — `printStackTrace` и severe без исключения; результат `renameTo` игнорировался, при неудачном переименовании `load()` повторно читал тот же битый файл и падал снова. `getFloat` ловил `Exception` в `printStackTrace` | `Configuration` | Битый конфиг крашил старт после неудачного rename вместо продолжения с дефолтами; невалидный float спамил стектрейс в stderr на каждый вызов | `renameTo` проверяется: reload только после успешного переименования, иначе ERROR с исключением и работа с дефолтами; `getFloat` пишет WARN с именем свойства, значением и дефолтом (и парсит один раз вместо трёх) |
| N3 | Остатки `printStackTrace` в runtime-путях: фолбэк генерации crash-report для extracted jar и дублирующий стектрейс после warning в парсере Techne-моделей | `CoreModManager`, `TechneModel` | Ошибки тонули в stderr без контекста FML-лога | Единые `FMLRelaunchLog`/`FMLLog` с исключением и контекстом (Techne: WARN со стеком вместо warning+print) |
| N4 | Динамические `BiomeType` (создаются через `EnumHelper.addEnum` в `getType`): расширение делалось `copyOf(..., ordinal)` — слота для нового типа не появлялось; акцессоры проверяли `idx > length` вместо `>=`; `addBiome` молча терял запись для нового типа (слот null) | `BiomeManager` | Работа с модовым типом биома падала AIOOBE при `idx == length` или молча не работала | `copyOf(ordinal + 1)`; `>=` во всех акцессорах; `addBiome` расширяет массив и создаёт `TrackedList` для нового типа; `getType(null)` — понятный `IllegalArgumentException` |
| N5 | `addVillageBiome` игнорировал параметр `canSpawn` и всегда добавлял биом в список спавна деревень; null-биом попадал в список | `BiomeManager` | Мод с `canSpawn=false` всё равно получал деревни в биоме; null-элемент в `villageSpawnBiomes` ломал генерацию деревень позже | `canSpawn=false` → `removeVillageBiome`; null-guard в add/remove |
| N6 | Та же off-by-one в `Type.getType` (`copyOf(ordinal)` без слота) и прямые индексации `typeInfoList[ordinal]` без проверок; `isBiomeRegistered(int/BiomeGenBase)` без bounds/null-проверок; null-элементы типов в `listSubTags`/`containsType` роняли запросы | `BiomeDictionary` | Модовый `Type` биома → AIOOBE при `registerBiomeType`/`getBiomesForType`; `isBiomeRegistered(300)` → AIOOBE публичного API | `copyOf(ordinal + 1)` + расширение capacity в `registerBiomeType`; bounds/null-guard'ы в `getBiomesForType`, обоих `isBiomeRegistered`, `getTypesForBiome`, `areBiomesEquivalent`, `isBiomeOfType`, `checkRegistration`, `containsType`, `listSubTags`; `getType(null)` — `IllegalArgumentException` |
| N7 | Цикл чтения записей в `setup` с пустым `catch (IOException)`: на битом потоке `getNextJarEntry` мог бесконечно выбрасывать и крутить петлю на старте без единого лога; LZMA- и JarOutputStream не закрывались | `ClassPatchManager.setup` | Зависание старта без диагностики на повреждённом `binpatches.pack`; утечка потоков при старте | Ошибка чтения логируется ERROR и прерывает цикл; потоки закрываются (LZMA после распаковки, `JarOutputStream` в finally, `JarInputStream` после чтения) |
| N8 | `readPatch`: `patchLength` из данных без проверок — отрицательная длина давала `NegativeArraySizeException`, обрезанные данные — `EOFException` наружу из `setup` без контекста имени патча | `ClassPatchManager.readPatch` | Краш старта голым исключением вместо понятного пропуска битой записи | Длина < 0 → WARN с длиной и пропуск; EOF/parse-ошибки ловятся и пишутся WARN с именем записи, запись игнорируется |
| N9 | `applyPatch`: при отсутствии байтов класса (`getClassBytes` вернул null) ветка checksum вызывала `hashBytes(null)` | `ClassPatchManager.applyPatch` | NPE прятал настоящую причину (нет класса / битый jar) | null нормализуется в пустой массив в начале цикла — дальше работает штатная checksum-диагностика с ожидаемым и фактическим значениями |
| N10 | `Splitter.withKeyValueSeparator` бросал `IllegalArgumentException` на записях `fml.modStates` без `=` | `Loader.disableRequestedMods` | Опечатка в `-Dfml.modStates` крашила preinit голым исключением Guava | Парсинг обёрнут: при `IllegalArgumentException` — WARN с текстом свойства и пропуск системного списка (состояния из файла применяются как обычно) |

### Проверено в этом проходе, сознательно не изменено

* `FMLSecurityManager` — индексы classContext защищены проверками длины (AIOOBE невозможен); семантику разрешённых exit-вызовов без рантайм-проверок не меняли.
* `AccessTransformer.main`/`MarkerTransformer.main`/`ServerLaunchWrapper` — `printStackTrace`/`System.exit` только в standalone CLI-тулах (принято ранее).
* `SplashProgress` — `printStackTrace` ведёт в `RuntimeException`/диагностику загрузки (проверено в H).
* `FMLHandshakeMessage` — разбор полей опирается на исключение буфера Netty, которое штатно закрывает канал через `exceptionCaught`; подтверждённого локального дефекта не найдено.
* `BiomeManager.TrackedList` — `isModded` не отслеживает удаление через итераторы; внутренний трекинг, на поведение не влияет.
* `VersionRange`/`Restriction` — в этом проходе подтверждающих дефектов не найдено (покрыты C-аудитами).

## Четырнадцатый аудит (v17): O1–O7

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| O1 | Счётчик сетевых id модов был обычным `static int assignedIds++` без синхронизации; имя хендлер-метода из аннотации резалось `substring(0, indexOf('('))` без проверки | `NetworkModHolder` | При параллельной регистрации модов два хендлера могли получить одинаковый localId; имя метода без `(` давало `StringIndexOutOfBoundsException` (substring до -1) на старте | `AtomicInteger.getAndIncrement()`; имя режется только при `paren >= 0` |
| O2 | `target.getAnnotation(SidedProxy.class)` мог вернуть null (поле без аннотации, но с ASM-записью), следующая строка падала NPE без контекста | `ProxyInjector` | NPE вместо понятной ошибки о поле без `@SidedProxy` | Null-guard с ERROR-логом и `LoaderException` с именем класса и поля |
| O3 | Конструктор `ShapedOreRecipe`: пустой/null рецепт, флаг mirrored без формы, непарная последняя пара символ/ингредиент роняли AIOOBE голым исключением | `ShapedOreRecipe` | AIOOBE без контекста рецепта на кривых вызовах из модов | Проверки длины: пустой рецепт, mirrored без следующего элемента, непарный хвостовой ингредиент → `RuntimeException` с дампом рецепта («Invalid shaped ore recipe: …») |
| O4 | `printModStates` дёргал `mc.getSource().getName()` без проверки — у части контейнеров source равен null | `LoadController.printModStates` | NPE внутри генерации crash-report — краш при краше, без FML-секции в отчёте | Null-guard: `unknown` вместо имени файла |
| O5 | В сообщении об ошибке ObjectHolder печаталось `field.getClass().getName()` — имя класса `java.lang.reflect.Field`, а не класса-владельца поля | `ObjectHolderRef` | Диагностика указывала не на то место | `field.getDeclaringClass().getName()` |
| O6 | Та же ошибка в логе ItemStackHolderRef: `field.getClass().getName()` вместо класса-владельца | `ItemStackHolderRef` | Лог об ошибке обработки @ItemStackHolder вёл не на тот класс | `field.getDeclaringClass().getName()` |
| O7 | Повторная конфигурация запуска (`configureForClientLaunch`/`configureForServerLaunch` со вторым лоадером/твикером) молча игнорировалась — первый экземпляр оставался без единого следа в логе | `FMLLaunchHandler.instance` | Тихая потеря второй конфигурации при необычных лаунчерах | WARN в FMLRelaunchLog при попытке переконфигурации с другим лоадером/твикером |

### Проверено в этом проходе, сознательно не изменено

* `ByteBufUtils` — `readVarInt` ограничен maxSize, отрицательные длины невозможны (проверено в начале прохода).
* `LanguageRegistry` — все потоки закрываются в finally (langStream, zip, FileInputStream-ы); `StringTranslate.parseLangFile`/`inject` полагаются на закрытие ZipFile в finally вызывающего кода.
* `Loader.sortModList`/`identifyDuplicates` — сортировка и поиск дублей корректны (TreeMultimap с компаратором по modId, ModSortingException обрабатывается с логом цикла).
* `EnumHelper.addEnum` — публичные пути без $VALUES логируют поля и возвращают null последовательно; семеня не меняли (вызывающие моды сами проверяют результат).
* `FluidRegistry` — `getFluid*` null-толерантны (HashBiMap), `isFluidDefault(null)` безопасен.
* `EventBus` — регистрация слушателей и проброс исключений корректны (B5–B6 ранее).
* `SimpleNetworkWrapper` — отправки синхронизированы на channels, как задумано; замечаний нет.
* `FMLServerHandler`/`FMLLaunchHandler` — кроме O7, дефектов, требующих правок, не найдено.

## Пятнадцатый аудит (v18): P1–P8

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| P1 | Рёбра зависимостей строились через `nameLookup` (куда ModAPIManager добавляет API-контейнеры), а рёбра зависимых (`before:`) — только через `Loader.isModLoaded` (namedMods): ограничение порядка `before:<api-mod>` молча терялось. Обратный случай: мягкая зависимость (`after:`/`before:`) на отключённый в конфиге мод — он есть в namedMods, но не является узлом графа → `addEdge` бросал криптографичный `NoSuchElementException` («Missing nodes from graph») | `ModSorter.buildGraph` | Порядок загрузки относительно API-модов мог не соблюдаться; мягкая зависимость на отключённый мод крашила сортировку | Оба цикла разрешают целевой мод через `nameLookup.get` и только если он фактически является узлом графа (множество graphNodes); импорт Loader убран |
| P2 | Имя missing-mapping без `:` → `substring(0, -1)` → `StringIndexOutOfBoundsException` на загрузке мира | `Loader.fireMissingMappingEvent` | Краш загрузки мира на битой/legacy записи вместо группировки по полному имени | `colon >= 0 ? substring : name` |
| P3 | `registerCrashCallable(null)` → позже NPE в `enhanceCrashReport` (`call.getLabel()`) внутри генерации crash-report | `FMLCommonHandler` | NPE при краше — краш при краше, без FML-секции в отчёте | Null игнорируется с WARN |
| P4 | `WorldAccessContainer.getDataForWriting` вернул null → `tagCompound.setTag(id, null)` ломал последующую сериализацию level.dat | `FMLCommonHandler.handleWorldDataSave` | NPE/битая запись при сохранении мира вместо пропуска мода | Null пропускается с WARN по modId |
| P5 | `DimensionManager.getProvider(dim)` для зарегистрированного, но незагруженного измерения → NPE на `getWorld(dim).provider` | `DimensionManager` | NPE публичного API вместо null | Null-safe: return null при отсутствии мира |
| P6 | `customProperties` в mcmod.info: дубли ключей или null k/v → Guava `ImmutableMap.Builder` бросал NPE/IllegalArgumentException в конструкторе мода | `FMLModContainer.constructMod` | Краш старта на кривом mcmod.info вместо пропуска записи | Сборка через HashMap (последнее значение побеждает), записи с null k/v пропускаются с WARN |
| P7 | После успешного логина `auth.getSelectedProfile()` мог быть null (аккаунт без профиля) → NPE в dev-login | `Yggdrasil.login` | NPE вместо понятной диагностики в FMLTWEAK-логе | Null-check профиля: ERROR-лог и ранний выход с исходным username |
| P8 | `GuiSlider` строил строку через `Double.toString`: значения ≥ 1e7 и < 1e-3 дают научную нотацию (`1.0E7`, `1.0E-4`) — отсечение дробной части резало по экспоненте, дисплей врал, а precision считался по мусору | `GuiSlider` (конструктор и updateSlider) | Неверное отображение и округление значений слайдеров на больших/малых диапазонах | `toPlainDecimalString`: BigDecimal.toPlainString (NaN/Infinity — прежний фолбэк), при отсутствии точки добавляется `.0` |

### Проверено в этом проходе, сознательно не изменено

* `TopologicalSort.addEdge` — при отсутствующих узлах бросает NoSuchElementException; после P1 null-узлы в граф не попадают.
* `FMLTweaker.acceptOptions` — `substring` по `=` защищён `contains("=")`; очистку launchArgs в `getLaunchArguments` не меняли (вызывается LaunchWrapper один раз).
* `VersionParser.parseVersionReference` — пустые сегменты отсекает Splitter с omitEmptyStrings; новых дефектов не найдено.
* `GameData.fixBrokenIds`/MissingMapping — ключи всегда с маркером `\u0001` и доменом; `charAt(0)` безопасен на внутренне сгенерированных ключах (P2 закрывает внешнюю границу в Loader).
* `ASMDataTable` — кэш containerAnnotationData строится один раз после регистрации всех контейнеров; порядок в Loader соблюдается.
* `GameRegistry.makeItemStack` игнорирует параметр stackSize (всегда 1) — давняя upstream-семантика, публичное поведение не меняли.
* `FMLHandshakeClientState` — аттрибут IS_LOCAL устанавливается NetworkDispatcher до запуска состояний; `checkModList` null-безопасен.
* `FMLModContainer.parseSimpleFieldAnnotation` — mc/f null-guard'ы и WARN-диагностика на месте.

## Шестнадцатый аудит (v19): Q1–Q6

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| Q1 | Per-ticket `ModId` перезаписывал переменную владельца холдера на каждой итерации: тикет без `ModId` после тикета с `ModId` наследовал чужого владельца (битый/руками правленый forcedchunks.dat) | `ForgeChunkManager.loadWorldTickets` | Тикет уходил не тому владельцу, колбэк не находился или находился чужой | Локальная `ticketModId` на итерацию; владелец холдера неизменен |
| Q2 | Не-`FMLProxyPacket` сообщения молча дропались в outbound-обработчике: сообщение терялось, `ChannelPromise` никогда не завершался (висящие фьючеры у `writeAndFlush`) | `FMLOutboundHandler.write` | Потенциальная потеря пакетов и утечка promise | Passthrough `ctx.write(msg, promise)` для чужих сообщений |
| Q3 | `ALL`/`DIMENSION`/`ALLAROUNDPOINT` дёргали `getMinecraftServerInstance().getConfigurationManager().playerEntityList` без проверок — при остановке сервера/без сервера NPE в сетевом потоке | `FMLOutboundHandler.OutboundTarget` | NPE при отправке пакетов в периоды без работающего сервера | Единый `onlinePlayers()` с null-guard'ами, пустой список при отсутствии сервера |
| Q4 | `findContainerFor(null)` → `ImmutableBiMap.get(null)` бросал NPE вместо null; ломал error-path `NetworkRegistry.registerGuiHandler(null, …)` | `FMLCommonHandler` | NPE вместо понятного RuntimeException о регистрации GUI в конструкторе | Null-guard в начале метода |
| Q5 | Тот же паттерн, что Q2: не-proxy сообщения дропались без завершения promise, а у proxy-сообщений promise не помечался успешным после `sendProxy` | `HandshakeInjector.write` | Висящие ChannelFuture на handshake-записях; потеря чужих пакетов в handshake-пайплайне | Passthrough для не-proxy; `promise.setSuccess()` после отправки proxy |
| Q6 | `unloadWorld`: `MinecraftServer.getServer().isServerRunning()` без null-check — на чистом клиенте без интегрированного сервера `getServer()` равен null | `ForgeChunkManager.unloadWorld` | NPE при выгрузке мира вне сервера | Null-guard: сервер отсутствует → трактуется как остановленный |

### Проверено в этом проходе, сознательно не изменено

* `Property` геттеры (getInt/getDouble/getIntList и др.) — фолбэки и WARN на месте, новых дефектов нет.
* `GuiConfigEntries` (Integer/Double/Boolean entries) — ввод пользователя везде под try/catch и char-фильтрами.
* `SplashProgress` — `printStackTrace` везде с последующим RuntimeException (принято в H-аудите); splash-thread работает до инициализации логгера.
* Добавленные строки патчей (`patches/minecraft`) — поиск по substring/indexOf/charAt/.get(0)/split/parse* без совпадений.
* `ZipperUtil` — только создание архивов (extraction нет, zip-slip неприменим); `FMLServerTweaker` — тонкий наследник FMLTweaker без изменений.
* `DimensionManager.setWorld` — цепочки `getServer()` вызываются при загружаемом сервере по построению.
* `NetworkRegistry` — обе стороны channels инициализируются в конструкторе; `DummyModContainer` возвращает пустые коллекции.

## Семнадцатый аудит (v20): R1–R6

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| R1 | `getName()` дёргал `modMetadata.name` без проверки — у контейнера до `bindMetadata` падало NPE, маскируя настоящую ошибку диагностики | `FMLModContainer` | NPE вместо modid при раннем/аварийном доступе к имени мода | Null-guard: фолбэк на `getModId()` |
| R2 | Цепочка `client.getLanguageManager().getCurrentLanguage().getLanguageCode()` без проверок — на раннем старте клиента любой null в цепочке ронял вызовы `FMLCommonHandler.getCurrentLanguage()` | `FMLClientHandler` | NPE в клиентских модах при запросе языка до полной инициализации | Null-guard по всей цепочке, фолбэк `en_US` |
| R3 | Пустой/битый `level.dat`: `readCompressed` возвращает null без исключения → `leveldat.getCompoundTag` падал NPE в меню выбора мира вместо фолбэка на `level.dat_old` и предупреждения | `FMLClientHandler.tryLoadExistingWorld` | NPE при клике на повреждённый мир | Null трактуется как нечитаемый файл: пробуется бэкап, затем WARN и выход |
| R4 | Серверный JSON статус-пинга с дублирующимися `modid` в modList: `ImmutableMap.Builder.build()` бросал IllegalArgumentException («Duplicate key») на клиенте при обработке ответа любого сервера | `FMLClientHandler.bindServerListData` | Краш/битый список серверов от кривого или вредоносного сервера | Сборка через HashMap (последнее значение побеждает) + ImmutableMap.copyOf внутри ExtendedServerListData |
| R5 | `IMCEvent.getMessages()` при null activeContainer → NPE (событие вне штатной доставки LoadController) | `FMLInterModComms.IMCEvent` | NPE вместо пустого списка сообщений | Null-guard: пустой список |
| R6 | `guiFactories` инициализируется только в `finishMinecraftLoading`; вызовы `getGuiFactoryFor` раньше (пути ошибок загрузки) падали NPE | `FMLClientHandler` | NPE при открытии списка модов в аварийных сценариях | Null-guard: return null |

### Проверено в этом проходе, сознательно не изменено

* `FMLNetworkHandler` (openGui/spawn/checkModList/enhanceStatusQuery) — null-пути закрыты (Q4 в findContainerFor), новых дефектов нет.
* `NetworkDispatcher` — переходы состояний, `cleanAttributes`, `VanillaTimeoutWaiter` (future отменяется в handlerRemoved); `valueOf` типа в abortClientHandshake — только внутренняя константа «VANILLA».
* `FMLHandshakeServerState` — WAITINGCACK принимает любое сообщение (состояние ack по дизайну); IS_LOCAL выставляется диспетчером.
* `FMLModContainer.bindMetadata` — internalVersion всегда заканчивается непустой строкой (фолбэк «1.0»), metadata после bind гарантированна.
* `ConfigElement.getDefaults` — парсинг дефолтов модов; поведение при битых дефолтах не меняли (риск семантики GUI).
* `beginMinecraftLoading`/`finishMinecraftLoading` — известные loader-исключения перехватываются в error-стейты; `detectOptifine` под catch-all.

## Восемнадцатый аудит (v21): T1–T6

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| T1 | Отправки `sendTo*` выставляли channel-атрибуты цели/аргументов и писали пакет без синхронизации: параллельные отправки из нескольких потоков могли перемешать target/args — пакет уходил не тому игроку/измерению. В `SimpleNetworkWrapper` та же логика защищена `synchronized(channels)` | `FMLEventChannel` | Гонка маршрутизации пакетов при многопоточной отправке | Все send*-методы обёрнуты в `synchronized (channels)` |
| T2 | Диагностика битых текстур дёргала `getSource().getPath()` и `resPath.getPath()` без проверок — NPE внутри отчёта об ошибках при null-источнике | `FMLClientHandler.logMissingTextureErrors` | NPE в диагностическом коде вместо отчёта | Null-guard'ы с фолбэком «unknown» |
| T3 | `lookupModSpawn(clazz, false)` не останавливался на точном классе: после промаха `keepLooking` пересчитывался от суперкласса — вызов с `false` (спавн-пакеты!) ходил вверх по иерархии; при входе `Object`/интерфейсе — NPE на `getSuperclass()`. Плюс NPE при `clazz==null` | `EntityRegistry.lookupModSpawn(Class, boolean)` | Чужие superclass-регистрации применялись к подклассам; NPE на краевых входах | Переписан цикл: точная проверка при `false`, подъём только при `true`, null/Oject-терминация безопасна |
| T4 | `OpenGuiHandler`: пакет от сервера при отсутствии локального игрока → NPE; `player.openContainer` мог оказаться null (мод не дал клиентский контейнер) → NPE на присваивании windowId | `OpenGuiHandler.channelRead0` | Краш клиента пакетом с кривого/раннего сервера | Null-guard'ы игрока и контейнера с WARN |
| T5 | Спавн сущности от неизвестного серверного мода: `lookupModSpawn(null, id)` падал NPE из Guava-multimap вместо предусмотренной понятной RuntimeException с modid/entityid | `EntityRegistry.lookupModSpawn(ModContainer, int)` | NPE вместо внятной ошибки спавна | Null mc → return null (дальше работает штатный путь ошибки) |
| T6 | `EntitySpawnHandler`: `getWorldClient()` мог быть null (adjust/spawn вне загруженного мира) → NPE; `clientPlayer` мог быть null в throwable-ветке | `EntitySpawnHandler` | NPE при гонке выгрузки мира | Null-guard'ы мира (WARN/понятная RuntimeException) и игрока |

### Проверено в этом проходе, сознательно не изменено

* `LoadController` (transition/propagate/buildModObjectList) — пути ошибок и деградация в ERRORED корректны.
* `NetworkDispatcher` — состояния хендшейка, `cleanAttributes`, таймаут vanilla-detector (future отменяется при удалении хендлера).
* `ForgeModContainer.syncConfig` — `blendRanges` при битом значении даёт пустой массив, потребитель в ForgeHooksClient защищён проверкой длины; `getConfig()` до инициализации — контракта не меняли.
* `ChunkIOProvider` — data-массив загрузчика всегда парный (vanilla-контракт); compound выставляется вместе с чанком.
* `SimpleIndexedCodec` — тонкий наследник проверенного FMLIndexedMessageToMessageCodec.
* `VillagerRegistry` — итерации по multimap-views безопасны; null-веса от хендлеров — их контракт.

## Девятнадцатый аудит (v22): U1–U5

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| U1 | `registerFluidContainer(Fluid, …)` при null-жидкости: `isFluidRegistered(null)` возвращает false, дальше `registerFluid(null)` падал NPE в `uniqueName(fluid.getName())` — до существующего downstream-guard'а в `registerFluidContainer(FluidContainerData)` | `FluidContainerRegistry` (обе перегрузки с `Fluid`) | NPE вместо отказа регистрации с предупреждением | Null-guard с WARN и `return false` в обеих перегрузках |
| U2 | Разрешение алиасов реестра шло рекурсией без защиты от циклов: циклическая цепочка алиасов давала StackOverflowError при любом lookup'е по имени | `FMLControlledNamespacedRegistry.getRaw(String)` / `containsKey(String)` | StackOverflowError на битом/циклическом alias-состоянии | Итеративный обход с `HashSet` посещённых имён; цепочка при цикле обрывается |
| U3 | ASM-обёртка хендлеров генерировала `INVOKEVIRTUAL` всегда, включая статические `@SubscribeEvent`-методы: первый вызов — IncompatibleClassChangeError | `ASMEventHandler.createWrapper` | Краш при первом событии у статических подписчиков | Для статических методов — `INVOKESTATIC` без instance/CHECKCAST |
| U4 | `FluidRegistry.registerFluid(null)` — NPE в `uniqueName()`; `getFluidName((FluidStack) null)` — NPE на `stack.getFluid()` | `FluidRegistry` | NPE публичного API на null-входах | Guard'ы: в `registerFluid` WARN + false, в `getFluidName` — null |
| U5 | `addClassEntry` дёргал `name.lastIndexOf('.')` без проверок: null или имя без точки — NPE/StringIndexOutOfBounds в discovery | `ModCandidate.addClassEntry` | Краш поиска модов на битом имени записи | Guard'ы null и `dotIdx <= 0` |

### Проверено в этом проходе, сознательно не изменено

* `FMLProxyPacket` — просмотрен целиком: ветки кодов и длина payload'а безопасны.
* `FMLDeobfuscatingRemapper` — SRG-парсинг и маппинги уже защищены проверками длины полей.
* `ForgeHooks.newChatWithLinks` — URI-схема кликабельных ссылок обработана try/catch.
* `GameData`/`FMLControlledNamespacedRegistry` verify-проверки при регистрации — строгие `IllegalStateException` оставлены как fail-fast для авторских ошибок модов: краш с понятным текстом лучше тихой порчи реестра.
* `FMLMessage.EntitySpawnMessage` — кодирование/декодирование согласованы.
* `HandshakeCompletionHandler` — null-dispatcher (повторный CompleteHandshake) уже обрабатывается WARN'ом без краша.

## Двадцатый аудит (v23): V1–V5

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| V1 | Legacy-путь загрузки реестровых данных (`ItemData` без `BlockedItemIds`) читал ключи прямо из NBT сейва и дёргал `charAt(0)`/`substring(1)` без проверок: пустой ключ (отсутствующий `K`) — StringIndexOutOfBoundsException при загрузке старого мира | `GameData.fixBrokenIds` | Краш загрузки мира с кривым/битым legacy-сейвом | Guard'ы null/empty в обоих циклах (пропуск/удаление с WARN), null-safe подстановки в диагностике |
| V2 | В discovery-пути два голых `Throwables.propagate(e)`: чтение файла класса в каталоге модов и парсинг mcmod.info — падение без контекста, какой именно файл/источник бит | `DirectoryDiscoverer`, `MetadataCollection.from` | Старт умирал с обёрнутым исключением без имени файла | ERROR-лог с путём файла / именем источника перед propagate (семантика не меняется) |
| V3 | `getChannel(name, side)` падал NPE при null-стороне или null-имени (`channels.get(null)` → null → `.get(name)`) | `NetworkRegistry.getChannel` | NPE публичного API на null-входах | Guard: null → return null |
| V4 | `registerGuiHandler(null, …)`: `findContainerFor(null)` корректно даёт null (v19), но лог строил `mod.getClass().getName()` и падал NPE, маскируя предусмотренную понятную ошибку регистрации | `NetworkRegistry.registerGuiHandler` | NPE вместо внятного RuntimeException | Null-safe тип в сообщении («null») |
| V5 | `EventBus.register(null)`/`unregister(null)` падали NPE из `ConcurrentHashMap` (null-ключ запрещён) вместо понятной диагностики | `EventBus` | NPE публичного API на null-цели | Явные guard'ы: register — ERROR + return, unregister — тихий return |

### Проверено в этом проходе, сознательно не изменено

* `WavefrontObject` (OBJ-модели) — regex-валидация строк и `resolveIndex` с проверкой границ уже стоят; NumberFormat/AIOOBE превращаются в ModelFormatException.
* `FluidStack.loadFluidStackFromNBT` / `FluidTank.readFromNBT` — null-safe, неизвестная жидкость даёт null.
* `DimensionManager.createProviderFor`/`unloadWorlds`/`loadDimensionDataMap` — исключения создания провайдера логируются с контекстом, null-compound обрабатывается.
* `ListenerList.getListeners` — synchronized-снапшот массива, `EventBus.post` безопасен при параллельной (де)регистрации.
* `Property.getInt`/`getDouble` — fallback на default при битом значении уже реализован.
* `MetadataCollection.from` — битый JSON (JsonParseException) уже логируется и игнорируется; V2 добавляет контекст только для прочих исключений.

## Двадцать первый аудит (v24): W1–W5

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| W1 | `loadFluidDefaults`: `defaultName.split(":",2)[1]` без проверки длины — имя без `:` (битый FluidIdMap-пакет от сервера или битый `DefaultFluidList` в сейве) роняло клиента/мир ArrayIndexOutOfBounds; `localFluidIDs.remove(oldFluid)` при `oldFluid == null` — NPE HashBiMap; null-fluid после `masterFluidReference.get(localDefault)` | `FluidRegistry` | Краш клиента при подключении с битыми fluid-defaults, краш загрузки мира | Guard'ы: длина результата split, null-элементы и null-id пропускаются с ERROR; входной сет не мутируется; null-tag перегрузки из сейва — тихий return |
| W2 | `registerFluidContainer((FluidContainerData) null)` падал NPE на первом же обращении к полю | `FluidContainerRegistry` | NPE публичного API регистрации | Null-guard с WARN и `return false` |
| W3 | `registerMessage` с null handler/requestType/side падал голыми NPE в глубине (`newInstance`, `getClass()`, `channels.get(null)`) | `SimpleNetworkWrapper` | Криптичный NPE вместо понятной ошибки регистрации сообщения | `IllegalArgumentException` с причиной для всех трёх параметров в обеих перегрузках |
| W4 | `ShapelessOreRecipe(null, …)` — голый NPE на `result.copy()` | `ShapelessOreRecipe` | NPE при регистрации рецепта вместо внятной ошибки | `IllegalArgumentException` при null-результате |
| W5 | `initDimension` писал ошибку hotload'а измерения в stderr (`System.err.println`) мимо лога | `DimensionManager.initDimension` | Диагностика терялась для лог-консоли | `FMLLog.warning` |

### Проверено в этом проходе, сознательно не изменено

* `VersionParser.parseVersionReference`/`parseRange` — проверки размера частей и LoaderException с ERROR-логом уже стоят.
* `ReflectionHelper` — все пути отказа обёрнуты в UnableTo* исключения с именами.
* `DirectoryDiscoverer` — null-результат `listFiles()` уже обработан WARN'ом.
* `FMLCommonHandler.handleServerStopped` — sidedDelegate/server/latch null-guard'ы уже стоят.
* Хвост `GameData` (registerBlock/registerItem) — строгие исключения fail-fast по дизайну реестра.
* `MetadataCollection` — битый JSON уже перехватывается с логом (контекст для прочих исключений добавлен в v23).

## Двадцать второй аудит (v25): X1–X5

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| X1 | `registerFuelHandler(null)` клал null в список хендлеров — каждый последующий запрос топлива печи падал NPE в цикле | `GameRegistry.registerFuelHandler` / `getFuelValue` | NPE при любом обращении к топливу после ошибочной регистрации | Null-guard при регистрации: WARN + отказ |
| X2 | `lookupFluidForBlock(null)` — NPE HashBiMap (null-ключи запрещены) | `FluidRegistry.lookupFluidForBlock` | NPE публичного API | Guard: null → return null |
| X3 | `registerProviderType(id, null, …)` записывал null-провайдер: `containsKey` после этого врал, создание провайдера измерению падало глубже | `DimensionManager.registerProviderType` | Отложенный NPE вместо отказа по контракту (`false` при невалидном вводе) | Null-guard → return false |
| X4 | `getSigningCertificate()`: `certificates[0]` без проверки длины и без проверки null CodeSource — AIOOBE/NPE (в `MinecraftDummyContainer` проверка длины уже была, в остальных двух контейнерах — нет) | `FMLContainer`, `ForgeModContainer` | Краш при получении сертификата для классов без CodeSource/сертификатов | Null-safe CodeSource + проверка `length > 0` |
| X5 | `EventBus.post(null)` — голый NPE на `event.getListenerList()` | `EventBus.post` | NPE публичного API | Guard: null → return false |

### Проверено в этом проходе, сознательно не изменено

* Патчи классов Minecraft (243 файла в `patches/`) — grep по добавленным строкам на parse/charAt/split-паттерны чист, кроме уже защищённого `NBTSizeTracker`.
* `AccessTransformer` — размер частей строки AT (2–3) и `parenIdx > 0` уже проверяются с понятной ошибкой.
* `LoadController.findActiveContainerFromStack` — `packageOwners` это ListMultimap: `containsKey` гарантирует непустой список.
* Парсинг зависимостей в `Loader` (`depparts`) — проверка размера уже стоит, parseFailure обрабатывается штатно.
* Хук-методы `ForgeHooks` (`onPickBlock`, `getTotalArmorValue` и др.) — вызываются патчами с гарантированно не-null аргументами; контракты внутренние.
* `FluidStack` конструкторы — null/unregistered жидкость уже отклоняется IllegalArgumentException с bigWarning.
* `FMLCommonHandler.raiseException`/`handleServerStopped` — null-guard'ы делегата уже стоят.
* `GameData` (missing-mappings) — строгие исключения по дизайну, перехватываются с понятным сообщением о повреждённом сейве.

## Двадцать третий аудит (v26): Y1–Y4

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| Y1 | `FluidIdMapMessage.fromBytes`: жидкость с сервера, которой нет на клиенте, давала `fluidIds.put(null, …)` — NPE HashBiMap; дублирующийся id в пакете — IllegalArgumentException; отрицательный размер списка не проверялся | `ForgeMessage.FluidIdMapMessage` | Краш клиента при подключении к серверу с битым/чужим fluid-map (вход от любого сервера) | Неизвестные и дублирующиеся записи пропускаются с ERROR; отрицательный размер клампится в 0 |
| Y2 | `logoFile` из mcmod.info мог быть явным JSON-null: `logoFile.isEmpty()` в GUI списка модов — NPE; `getPackImage()` дёргал `ImageIO.read(stream)` без проверки пустого имени и null-потока | `GuiModList`, `FMLFileResourcePack.getPackImage`, `FMLFolderResourcePack.getPackImage` | NPE при выборе мода с битым logoFile в списке модов | Null-guard'ы в трёх местах; пустой/отсутствующий логотип → null-картинка |
| Y3 | `DimensionManager.setWorld` безоговорочно дёргал `MinecraftServer.getServer().worldTickTimes` — NPE вне жизненного цикла сервера | `DimensionManager.setWorld` | NPE при hotload/unload в краевых фазах запуска/остановки | Локальная переменная сервера с null-проверкой в обеих ветках |
| Y4 | `DummyModContainer` с label/no-arg конструкторами оставляет `md == null` (сентинелы сортировщика), но `getModId`/`getName`/`getVersion`/`getDisplayVersion` разыменовывали md без проверки (в `toString` проверка была) | `DummyModContainer` | NPE публичного API контейнера | Null-safe фолбэки: modId — label или "dummy", name — label, version — "" |

### Проверено в этом проходе, сознательно не изменено

* Handshake-state классы (`FMLHandshakeClientState`/`ServerState`) — `FML_DISPATCHER`/`IS_LOCAL` выставляются в конструкторе `NetworkDispatcher` до потока сообщений; разыменования безопасны по построению.
* `OreDictionary.registerOreImpl` — null name/ItemStack/Item и незарегистрированные предметы уже обработаны с bigWarning (v15).
* `SimpleChannelHandlerWrapper` — null-ответ хендлера уже игнорируется штатно.
* `ModListHelper`/`FileListHelper` — длина частей и null-списки файлов уже проверяются.
* `ASMDataTable` — Guava-multimap геттеры не возвращают null (v13).
* `sidedDelegate` разыменования в `FMLCommonHandler` — делегат выставляется в `beginLoading` до загрузки модов; горячие пути уже защищены (v19), поголовный свип пользы не даёт.
* `ChannelRegistrationHandler` — только пробрасывает событие регистрации канала модам, реестр не мутирует.

## Двадцать четвёртый аудит (v27): Z1–Z4

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| Z1 | Запись mcmod.info без `modid` (или с явным null) клала в карту метаданных ключ null; контейнер такого «API»-мода получал null-modid, и компаратор дубликатов при старте падал NPE | `MetadataCollection.parseModMetadataList` (+ `Loader.identifyDuplicates` компаратор) | Краш старта на битом mcmod.info вместо понятной диагностики | Записи с null-modid пропускаются с ERROR при парсинге метаданных |
| Z2 | Сборка handshake `ModList`: null modid/version мода роняли `writeUTF8String` NPE при отправке списка модов (версия с явным JSON-null в mcmod.info) | `FMLHandshakeMessage.ModList` | NPE при рукопожатии вместо пропуска битой записи | Null modid пропускается с WARN, null version → "" |
| Z3 | `canHarvestBlock`/`canToolHarvestBlock` без null-проверок на блок (и игрока): `block.getMaterial()` — голый NPE публичного API | `ForgeHooks` | NPE вместо штатного `false` | Guard'ы: null → return false |
| Z4 | `DummyModContainer.getMetadata()` возвращал null при label/no-arg конструкторах (в отличие от контракта `FMLModContainer`); потребители метаданных (GUI списка модов) падали NPE | `DummyModContainer.getMetadata` | NPE у вызывающих при null-метаданных dummy-контейнера | Ленивая инициализация пустых метаданных с modId/name из геттеров |

### Проверено в этом проходе, сознательно не изменено

* `ListenerList` — границы busID гарантированы конструктором `EventBus` (`resize` до регистрации); гонок нет, все методы синхронизированы.
* `SideTransformer` — цикл по парам аннотации ограничен `size()-1`, null-аннотации обработаны.
* `JarDiscoverer` — битый jar уже логируется WARN'ом и игнорируется целиком (v15), LoaderException пробрасывается в `ModDiscoverer`.
* `ASMModParser.validate()` — пустой (проверка версии класса закомментирована upstream).
* `Configuration.save()` — исключения записи обрабатываются в try/catch; file всегда задан конструктором.
* `sidedDelegate` разыменования — делегат ставится в `beginLoading` до мод-кода (см. v26).
* Поля `ModMetadata` инициализированы дефолтами; явные JSON-null для строк — ответственность guard'ов в точках потребления (Y2, Z2).

## Двадцать пятый аудит (v28): AA1–AA4

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| AA1 | `ItemFluidContainer.fill` в doFill-ветке не проверял null результата `loadFluidStackFromNBT` (битый/неизвестный Fluid-тег в стеке): `stack.isFluidEqual` — NPE; в !doFill-ветке проверка была. Плюс методы падали NPE на null-контейнере | `ItemFluidContainer` (getFluid/fill/drain) | NPE при заполнении контейнера с повреждённым тегом жидкости | Null-stack трактуется как пустой контейнер (тег перезаписывается новой жидкостью); guard'ы null-контейнера во всех трёх методах |
| AA2 | `Loader.getCustomModProperties(modId)` для незагруженного мода падал голым NPE на разыменовании результата карты | `Loader.getCustomModProperties` | NPE публичного API | Неизвестный modId → пустая карта |
| AA3 | `hasChannel`/`channelNamesFor` с null-стороной (и null-имени канала) падали NPE на `channels.get(null)` / CHM containsKey(null) — вразрез с уже исправленным `getChannel` (v23) | `NetworkRegistry` | NPE публичного API | Guard'ы: null → false / пустое множество |
| AA4 | `newChannel(name, handlers)` с null-массивом или null-элементом handlers падал голым NPE глубоко в Netty при создании EmbeddedChannel | `NetworkRegistry.newChannel` (обе перегрузки) | Криптичный NPE вместо понятной ошибки регистрации канала | Валидация handlers в едином стиле с существующими проверками (RuntimeException с причиной) |

### Проверено в этом проходе, сознательно не изменено

* Статики `FluidContainerRegistry` — null-guard'ы уже стоят во всех публичных методах.
* `VillagerRegistry` — null-хендлеры падают сразу при регистрации (Guava multimap / getComponentClass), отложенных падений нет.
* `Loader.getFMLBrandingProperties` — отсутствующий ресурс корректно даёт пустые свойства (NPE загрузки перехватывается).
* `readInjectedDependencies` — весь парсинг в try/catch с ERROR и полным пропуском файла.
* `MarkerTransformer` — размер частей строки конфигурации проверяется с понятной ошибкой.
* `FMLSecurityManager` — deny-by-design, короткая реализация.
* `Event`/`ListenerList` — границы и phase обрабатываются по построению.

## Двадцать шестой аудит (v29): AB1–AB4

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| AB1 | `CompleteHandshake.fromBytes`: `Side.values()[buf.readByte()]` без проверки диапазона — байт ordinal вне 0..1 (битый/крафтовый пакет) давал ArrayIndexOutOfBoundsException в кодеке | `FMLMessage.CompleteHandshake` | AIOOBE при декодировании вместо чистого дисконнекта с причиной | Проверка диапазона ordinal → `DecoderException` с понятным сообщением |
| AB2 | `DimensionMessageHandler`: регистрация измерения с неизвестным клиенту providerId пробрасывала IllegalArgumentException из `registerDimension` прямо в Netty-канал — логин обрывался стектрейсом | `DimensionMessageHandler.channelRead0` | Дисконнект при несовпадении модов вместо игнорирования одного измерения | Catch IAE → ERROR-лог с dimension/provider id, регистрация игнорируется |
| AB3 | В catch-блоке `initializeLoader` лог строил аргумент `canonicalModsDir.getAbsolutePath()`, но при IOException на первом же `getCanonicalPath()` поле ещё null — NPE маскировал исходную ошибку | `Loader.initializeLoader` | NPE в диагностическом пути вместо LoaderException с причиной | Лог по исходному `modsDir` |
| AB4 | Семь runtime-вызовов `e.printStackTrace()` в SplashProgress (захват GL-контекста, текстуры) писали стектрейс в stderr мимо лога (переопределения printStackTrace в EnhancedRuntimeException — по дизайну, не тронуты) | `SplashProgress` | Диагностика только в stderr, нет в fml-логе | `FMLLog.log(ERROR, e, ...)` на всех семи точках |

### Проверено в этом проходе, сознательно не изменено

* `HandshakeAck.phase` — значение только пишется/читается, как индекс массива нигде не используется.
* `HandshakeMessageHandler` — начальное состояние выставляется в `channelActive` при создании EmbeddedChannel в конструкторе `NetworkDispatcher`.
* `Loader.activeModContainer()`/`getActiveModList()` — null-safe относительно modController.
* `FluidStack.isFluidEqual/containsFluid/isFluidStackIdentical` — null-safe.
* `DimensionManager.getIDs(check)` — leak-детект по weak-карте безопасен.
* `ForgeRuntimeCodec`/`FMLHandshakeCodec` — тонкие делегаты в `FMLIndexedMessageToMessageCodec` (release буфера — v15).
* `FMLNetworkHandler.openGui`/`getEntitySpawningPacket` — null-guard'ы mc/EntityRegistration уже стоят.
* `printStackTrace` в `main()` утилит-трансформеров и в `EnhancedRuntimeException` — по дизайну, не рантайм-пути.

## Двадцать седьмой аудит (v30): AC1–AC4

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| AC1 | `searchDirForLanguages` итерировался по `source.listFiles()` без null-check (недоступный/исчезнувший каталог → NPE, не ловился catch(IOException)); сам catch в `loadLanguagesFor` был пустым — ошибки загрузки локализации терялись молча | `LanguageRegistry` | NPE при сканировании недоступного каталога ассетов; тихий пропуск битых переводов без диагностики | Null-guard с WARN и пропуском каталога; IOException логируется с именем источника |
| AC2 | `readPatch`: `new byte[patchLength]` до чтения данных — повреждённый binpatch с заявленной длиной больше размера файла аллоцировал массив до OOM (OOME не ловится catch(Exception)) | `ClassPatchManager.readPatch` | OutOfMemoryError на битом/подменённом патче вместо WARN и пропуска | Проверка `patchLength > patchData.length` до аллокации |
| AC3 | `bindServerListData`: серверный JSON (`clientModsAllowed`) читался `getAsBoolean()` только под has() — объект/массив от сервера давал IllegalStateException; при этом `startupConnectionData.countDown()` после точки отказа не выполнялся | `FMLClientHandler.bindServerListData` | Краш клиента вредоносным/битым серверным ответом; зависший latch ожидания данных сервера | Проверка isJsonPrimitive перед чтением; countDown в finally |
| AC4 | `FMLSanityChecker`: разыменования `codeSource.getLocation()` без null-check (свой CodeSource, CodeSource ClientBrandRetriever, две строки лога) — NPE в sanity-check вместо понятной диагностики при нестандартной загрузке классов | `FMLSanityChecker.call` | NPE на старте в кастомных лаунчерах вместо severe-сообщения | Null-guard CodeSource/Location во всех точках; неприменимый путь трактуется как dev-окружение |

### Проверено в этом проходе, сознательно не изменено

* `ZipperUtil.zip` — `listFiles()` уже null-guarded с WARN.
* `Property.isDefault/getIntList/isIntList` — списки валидируются перед парсингом; битые значения пропускаются с предупреждением; длины values/defaultValues сравниваются до индексации.
* `WavefrontObject` — длины токенов проверяются до индексации, NumberFormatException обёрнута в ModelFormatException с номером строки.
* `Configuration.load` — битые строки бросают RuntimeException с файлом и номером строки осознанно.
* `GuiConfigEntries.IntegerEntry/DoubleEntry` — ввод ограничен, парсинг в try/catch(Throwable), пустой ввод обработан.
* `GameData` charAt(0) — защищён isEmpty-проверками v23.
* `LoadController.findActiveContainerFromStack` — containsKey перед get(0).
* `ForgeHooks.onPlayerBlockPlace` ветка — size() проверен перед get(0); `ForgeEventFactory.onPlayerMultiBlockPlace`/`MultiPlaceEvent` вызываются только оттуда с size>1.
* `ForgeMessage` — только DimensionRegisterMessage (AB2) и FluidIdMapMessage (Y1).
* `FMLDeobfuscatingRemapper` — containsKey-then-put по внутренним SRG-данным (доверенные).
* `FMLSanityChecker` внутреннее чтение jar — уже в catch(Throwable) с ERROR-логом.

## Двадцать восьмой аудит (v31): AD1–AD5

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| AD1 | `ForgeCommand.mean(long[])` без проверки null/пустого массива; вызывающие передают `worldTickTimes.get(dim)` — для зарегистрированного, но незагруженного измерения get() возвращает null | `ForgeCommand.displayTPS` | NPE/ArithmeticException в `/forge tps` вместо пропуска измерения | Guard null/empty в mean(); summary-цикл пропускает измерения без tick times |
| AD2 | Остаток неполного guard'а v26: `setWorld` проверял локальный `server != null` для tickTimes, но финальное присваивание `MinecraftServer.getServer().worldServers` разыменовывал статик без проверки | `DimensionManager.setWorld` | NPE при setWorld без запущенного сервера (клиент/остановка) | Присваивание через null-checked локальную переменную |
| AD3 | `ZipperUtil.backupWorld()` разыменовывал `getMinecraftServerInstance()` без проверки — на чистом клиенте инстанс null | `ZipperUtil.backupWorld` | NPE вместо обрабатываемого IOException в путях ремапа GameData (вызывающие ловят именно IOException) | Явный IOException с понятным сообщением при отсутствии сервера |
| AD4 | Пустой catch(IOException) при чтении `forcedchunks.dat` — битый файл молча трактовался как «нет форсированных чанков» | `ForgeChunkManager.savedWorldHasForcedChunkTickets` | Тихая потеря форсированных чанков без диагностики | WARN-лог с исключением и путём |
| AD5 | Ссылка вида `"@"` (только разделители): Splitter с omitEmptyStrings даёт пустой список → `parts.get(0)` IndexOutOfBounds вместо предусмотренного RuntimeException | `VersionParser.parseVersionReference` | IOOBE на битой строке зависимости | Проверка isEmpty в общем invalid-условии |

### Проверено в этом проходе, сознательно не изменено

* Пустые catch в целом по коду: подавляющее большинство — легитимные close()-hush в finally с комментариями (Loader, Directory/JarDiscoverer, ASMModParser, ClassPatchManager `ignored`, FMLSanityChecker) и осознанные пробы (EventSubscriptionTransformer ClassNotFound, ForgeHooks URI scheme).
* `NetworkDispatcher.abortClientHandshake` — `ConnectionType.valueOf(type)` вызывается только с константой "VANILLA".
* `getResourceAsStream` без проверки: `Loader.getFMLBrandingProperties` (null → caught Exception → пустая карта, поведение корректно), `MetadataCollection.from` (явный null-guard), `FMLInjectionData` (null-guard с фолбэком "missing"), `GuiModList` logo (null-guard), `ClassPatchManager.setup` (null-guard с ERROR).
* `Thread.sleep` в `FMLClientHandler` (InterruptedException пробрасывается по сигнатуре), `FMLServerHandler` (цикл подтверждения).
* `Matcher.group(` в LanguageRegistry/Configuration/ModDiscoverer — после matches().
* `ZipperUtil.zip` listFiles — уже guarded (v30-проверка повторно подтверждена).
* Vanilla-патчи (322 файла): паттернов values()[]/parseInt/charAt(0)/substring(1) не найдено.

## Двадцать девятый аудит (v32): AE1–AE4

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| AE1 | `readUTF8String`: длина строки с провода использовалась без сверки с оставшимися байтами пакета — усечённый/крафтовый пакет давал IndexOutOfBounds из Netty вместо диагностируемой ошибки декодирования | `ByteBufUtils.readUTF8String` | IOOBE в кодеке на битом пакете (handshake и simpleimpl-сообщения модов) | Проверка `len < 0 || len > readableBytes` → DecoderException с длиной и остатком |
| AE2 | `UsernameCache.load`: JSON с null-значением (`"uuid": null`) → `ConcurrentHashMap.putAll` бросал NPE, не ловившийся catch (JsonSyntax/IOException) | `UsernameCache.load` | Краш на старте по битой руке usernamecache.json вместо пропуска записи | Поэлементная загрузка с проверкой key/value != null и WARN |
| AE3 | `loadFluidStackFromNBT` принимал Amount <= 0 из NBT (крафтовый ItemStack с клиента/мира) — отрицательное количество жидкости ломало семантику хендлеров (drain/fill инвертировались) и писалось обратно в NBT | `FluidStack.loadFluidStackFromNBT` | Отрицательные/нулевые FluidStack в игре вместо отсутствующего ста expected | Amount <= 0 → null (отсутствующий ключ Amount тоже даёт 0 → null) |
| AE4 | `FakePlayerFactory.get/getMinecraft` с null world/profile падали NPE глубоко в конструкторе EntityPlayerMP/FakePlayer | `FakePlayerFactory` | Непрозрачный NPE при вызове до загрузки мира | Fail-fast IllegalArgumentException на границе API |

### Проверено в этом проходе, сознательно не изменено

* Голых `toLowerCase()/toUpperCase()` без локали в кодовой базе нет (0 совпадений); все `getBytes()` — с явным UTF-8 (Guava Charsets).
* Статических `SimpleDateFormat` нет; `String.format` с переменной-форматом — только внутренняя helper-точка FMLRelaunchLog (литеральные вызовы) и ForgeVersion с Locale.ENGLISH.
* `readVarInt` — maxSize enforced, для 2/3-байтных использований значения неотрицательны.
* `ForgeDirection.getOrientation` — bounds-guarded с UNKNOWN-фолбэком.
* `DungeonHooks.removeDungeonMob` — remove + немедленный return, CME не возникает.
* `GuiEditArrayEntries.recalculateState` — сравнения длин перед индексацией defaults/beforeValues; конструктор парсит уже отфильтрованные типизированные списки Property.
* `ForgeCommand` остальные ветки — проверки длины args, parseIntBounded; `doTPSLog` — пустой upstream stub (no-op, не краш).
* `CertificateHelper` — null-safe fingerprint по обоим алгоритмам.
* `GameRegistry.registerBlock` null block — assert + общий catch → LoaderException (приемлемо).
* `FMLOutboundHandler.validateArgs` уже отклоняет null/неверные target-аргументы; downstream SimpleNetworkWrapper.sendTo покрыт.
* `OreDictionary.registerOreImpl/getOreName` guarded; `getOreID(null)` создаёт мусорную запись, но краш-пути из неё не найдено.
* `EntityRegistry` name-варианты addSpawn/removeSpawn guarded с WARN.
* `BiomeDictionary` — все геттеры null/bounds-guarded (новее upstream).
* `StartupQuery`/`FMLServerHandler` — InterruptedException пробрасывается корректно.
* `ObfuscationReflectionHelper` — делегирование с логом и rethrow.
* Чтение NBT — присутствует патч NBTSizeTracker (лимиты размера/глубины).
* `AsynchronousExecutor` — upstream-код с документированными контрактами.
* Циклы ModList/RegistryRemap в FMLHandshakeMessage ограничены исчерпанием пакета.
* Все шесть сайтов `getServer()`/`getMinecraftServerInstance()` в локальные переменные — null-checked (повторная сверка после AD2/AD3).

## Тридцатый аудит (v33): AF1–AF4

| # | Находка | Где | Симптом | Решение |
|---|---|---|---|---|
| AF1 | `ComparableVersion.parseVersion(null)` → NPE на `version.toLowerCase`. Null-версия реальна: явный `"version": null` в mcmod.info (Gson зануляет поле вопреки дефолту `""`) и dummy-контейнеры без extraData | `ComparableVersion.parseVersion` | NPE при сортировке/проверке зависимостей мода с битой версией | Null трактуется как пустая строка на входе parseVersion |
| AF2 | Явные JSON-null в mcmod.info зануляли поля ModMetadata вопреки безопасным дефолтам: `authorList` (NPE в Joiner у getAuthorList), `dependencies/dependants/requiredMods` (NPE в ModSorter/Loader), `name` и прочие строки (null в GUI/сообщения) | `MetadataCollection.parseModMetadataList` | Краши на битом mcmod.info вместо дефолтов | Нормализация null-полей (строки → "", коллекции → пустые) при парсинге, рядом с Z1-проверкой modid |
| AF3 | `getMetadataForId` для отсутствующего ресурса создавал dummy-метаданные с null name/version (вызовы с null extraData — MCP, optifine) | `MetadataCollection.getMetadataForId` | Null-имя/версия у dummy-контейнеров протекали в GUI и version-сравнения | Dummy: name → modId, version → "" при отсутствии |
| AF4 | `ModMetadata.getAuthorList()`: `Joiner.join(authorList)` без защиты — null-список или null-элементы (программные метаданные в обход парсера) давали NPE | `ModMetadata.getAuthorList` | GUI-список модов падал на битых авторах | Null-список → "", null-элементы пропускаются (skipNulls) |

### Проверено в этом проходе, сознательно не изменено

* `ForgeVersion` — стаб без загрузки ресурсов (update-check удалён в v4); статическая инициализация безопасна.
* `VersionRange.createFromVersionSpec(null)` возвращает null по контракту; `createFromVersion` при null-версии теперь проходит через AF1-guard.
* `screenshots` — поле никем не читается (только присваивается в FMLContainer/ForgeModContainer), краш-пути нет.
* `FMLModContainer.getName` — metadata==null уже обрабатывается (v20); null-имя после AF2/AF3 не возникает из штатных путей.
* `LoadController.disableMod` — `errors.get(modId)` на Multimap никогда не null.
* `eventChannels.get(modId)` в dispatchStateEvent — инвариант построения (шина есть у каждого мода из modList) соблюдён.
* `Loader.readInjectedDependencies` — JSON-поля без has()-проверок, но весь блок в catch(Exception) с ERROR-логом и пропуском файла.
* `ASMDataTable.getAll` — SetMultimap.get() никогда не возвращает null.
* `NetworkDispatcher.channelRead0` — instanceof-диспетч с fireChannelRead для необработанного.
* `OreDictionary.getOreID(ItemStack)` — null-guarded.
* `ArtifactVersionAdapter` — битые типы ловятся catch в MetadataCollection.from с ERROR-логом (v23).

## Тридцать первый аудит (v34): AG1–AG3

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AG1 | `FluidTank` не проверял знак количества: `drain(-N)` создавал жидкость из ничего, `fill(-N)` выкачивал бак; отрицательные количества приходили из вычислений мода / с провода (`FluidTank.fill/drain`) | `fill` при `amount <= 0` → 0, `drain` при `maxDrain <= 0` → null |
| AG2 | `Configuration.getCategory(null)` — NPE на `contains()` посередине иерархии вместо понятной ошибки (`Configuration.getCategory`) | `IllegalArgumentException` при null-имени категории |
| AG3 | `Property.isDoubleValue()` падал NPE на null-значении (`parseDouble(null)` не ловился catch'ом NFE; `isIntValue`/`isBooleanValue` были null-safe) | `value == null → false` перед парсингом |

### Проверено в этом проходе, сознательно не изменено

* `FMLLaunchHandler.side()` — поле выставляется на этапе configure запуска до любых hook/мод-вызовов; вызовы до configure — вне жизненного цикла.
* `FMLNetworkHandler.checkModList` — карты всегда не-null по построению вызывающих (handshake ModList, bindServerListData); NetworkModHolder.check на них безопасен.
* `FMLInterModComms.enqueueMessage` — null source/target обрабатываются (findContainerFor null-safe с v19, isModLoaded(null) → false).
* `Property.getBoolean/isBooleanValue` — null-safe по построению («true».equalsIgnoreCase(value)).
* `Property.getInt` по int-пути — parseInt(null) даёт NFE и ловится в fallback (асимметрия с double закрыта AG3 — именно она и была находкой).
* `Loader.readInjectedDependencies` — поля JSON без has()-проверок, но весь блок в catch(Exception): ERROR-лог и пропуск файла (файл пользовательский).

## Тридцать второй аудит (v35): AH1–AH3

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AH1 | Строки лога «контейнер не найден» в `ForgeChunkManager` сами падали NPE при null-моде (`mod.getClass()` в аргументе лога, 3 сайта) — диагностика маскировала причину | Null-safe имя класса в логах: `(mod == null ? "null" : mod.getClass().getName())` |
| AH2 | `requestTicket` с null-world (`getWorld` незагруженного измерения) создавал запись под null-ключом — тихая порча реестра тикетов | `world == null` → ERROR-лог + return null в начале `requestTicket` |
| AH3 | Дубли имён каналов в REGISTER-пакете роняли `ImmutableSet.copyOf` IllegalArgumentException'ом и рвали соединение (`ChannelRegistrationHandler`) | Дедупликация через HashSet перед ImmutableSet |

### Проверено в этом проходе, сознательно не изменено

* `FluidContainerRegistry.fillFluidContainer` — отрицательный amount просто не проходит `>=` проверку → null, безопасно по построению.
* `ForgeChunkManager.forceChunk/unforceChunk/releaseTicket` — null-ticket уже guard'ятся штатно.
* `NetworkModHolder.DefaultNetworkChecker` — карты вызывающих не-null; версия "" после Z2/AF1 безопасна.
* `HandshakeAck.phase` — значение только пишется (ordinal состояния), как индекс/ключ нигде не читается.
* `FMLInterModComms.enqueueMessage` — null sourceMod/target обрабатываются штатно (findContainerFor, isModLoaded).
* `Configuration` с null-имем property — имя пишется как «null» при сохранении (порча конфига, но не краш; путь — ошибка мода-передающего, не внешний ввод).

## Тридцать третий аудит (v36): AI1

Формат этого и последующих разделов — по обновлённому правилу в начале
журнала: две графы (ошибка / решение), кратко по сути; таблицы v34/v35
переписаны в ту же форму.

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AI1 | `fml.readTimeout`/`fml.loginTimeout` из `-D`-флагов не валидировались на знак: `loginTimeout=0` мгновенно отрезал **все** логины («Took too long to log in» на первом тике, патч NetHandlerLoginServer сравнивает счётчик с 0), отрицательные тихо отключали оба таймаута (`FMLNetworkHandler`, патчи NetworkSystem/NetHandlerLoginServer) | Неположительное значение → дефолт (30 / 600) в `parsePositiveInt`; непарсируемые уже падали в дефолт через tryParse |

### Проверено в этом проходе, сознательно не изменено

* `FMLPropertyInts.parseInt` — непарсируемые значения → дефолт (tryParse); `badPacketCounter<=0` трактуется как отключённая диагностика (guard в FMLProxyPacket).
* `getGrassSeed` — null-seed уже guard'ится; веса SeedEntry — контракт WeightedRandom (IAE при сумме<=0 задокументирован).
* `DimensionManager.createProviderFor` — catch с внутренним guard'ом исходного исключения (не маскирует).
* `FMLNetworkHandler.channelPair` — инициализируется регистрацией FML-контейнера раньше любых handshake-вызовов.
* Клиентские `.get().toString()` в config-GUI — типобезопасные Property.get() по построению.

## Тридцать четвёртый аудит (v37): AJ1–AJ2

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AJ1 | Публичные запросы `Loader` (`isModLoaded`, `getModState`, `getModObjectList`, `isInState`) падали NPE до `loadMods()` — `modController` ещё null; окно реально: coremod/setup-фаза раньше loadMods, а соседи `getActiveModList`/`activeModContainer` guard уже имели | Null-guards с безопасными дефолтами как у соседей (false / AVAILABLE / пустая BiMap / false) |
| AJ2 | `Loader.getConfigDir()` до `loadMods()` возвращал null (`canonicalConfigDir` выставляется только в `initializeLoader`): coremod, читающий каталог конфига на setup-фазе, получал NPE в `getPath()` или относительный путь-ловушку | Фолбэк `new File(minecraftDir, "config")`, пока канонический каталог не разрешён |

### Проверено в этом проходе, сознательно не изменено

* `FMLDeobfuscatingRemapper.setup` — null-стрим SRG: явный IOException с именем ресурса + ERROR-лог.
* `AdvancedModelLoader.loadModel` — проверки расширения/лоадера с IAE; null-resource — misuse вызывающего.
* `FMLInjectionData.data()` — null minecraftHome даёт относительный путь в UsernameCache, не краш.
* `MinecraftForge.addGrassSeed` + `ForgeHooks.getGrassSeed` — null-seed уже guard'ится при чтении.
* `FMLCommonHandler.instance()` — INSTANCE ставится на launch-setup раньше coremod/мод-кода; pre-init окон у вызывающих нет.
* `Loader.instance()` — лениво создаёт Loader, не null.

## Тридцать пятый аудит (v38): AK1

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AK1 | Битое значение в пользовательском `config/splash.properties` (`logoOffset=abc`, `bar=#blue`) роняло старт клиента: `getInt/getHex` делали `Integer.decode` без try/catch — NumberFormatException из `SplashProgress.start()` до главного меню (отсутствующий файл дефолты давал, битое значение — нет) | Перехват NumberFormatException в `getInt/getHex` → WARN + дефолт |

### Проверено в этом проходе, сознательно не изменено

* `GameData` — реестры в static final, инициализация при загрузке класса.
* `SplashProgress.Texture` — frames==0 по пользовательскому forgeTexture возможен, но конструктор ловится catch-all splash-потока (лог, игра продолжается); файл полностью подконтролен пользователю.
* `FMLCommonHandler.findContainerFor` — цепочка через getReversedModObjectList теперь безопасна после AJ1 (пустая карта до loadMods).

## Тридцать шестой аудит (v39): AL1

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AL1 | `Loader.getModState(null)` падал NPE внутри `LoadController.getModState` (`selectedMod.getModId()`) при живом контроллере; триггер — штатный chained-lookup `getModState(getIndexedModList().get(unknownId))` | `selectedMod == null` → `ModState.AVAILABLE` (тот же дефолт, что у LoadController для неизвестных модов) на границе Loader |

### Проверено в этом проходе, сознательно не изменено

* `ProgressManager.pop` — deprecated unstable API; внутренние балансы Loader соблюдены.
* `FluidRegistry` геттеры — null-толерантны (HashBiMap + Integer-check).
* `AccessTransformer` конфиг — размер строки проверяется с именем линии в исключении (осознанно).
* `SimpleNetworkWrapper` wrong-side send — отклоняется OutboundTarget-валидацией на записи.
* `CoreModManager` — `FMLLaunchHandler.side` выставляется configure'ом раньше загрузки coremod'ов.

## Тридцать седьмой аудит (v40): AM1–AM3

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AM1 | `ShapedOreRecipe` с null-результатом падал голым NPE на `result.copy()` при регистрации рецепта; соседний `ShapelessOreRecipe` в той же ситуации уже бросал понятный IAE — асимметрия API | Null-результат и результат без предмета → IAE в начале конструктора, как у shapeless-соседа |
| AM2 | `AdvancedModelLoader.loadModel(null)` падал NPE на `resource.getResourcePath()` вместо документированного IAE («ресурс не понятен»); `registerModelHandler(null)` — NPE на `getSuffixes()` | Явные null-проверки: loadModel → severe-лог + IAE как у соседних веток отказа; registerModelHandler → IAE |
| AM3 | `ShapelessOreRecipe` с null-массивом рецепта падал NPE в for-each; `ShapedOreRecipe` тот же случай уже отклонял RuntimeException «no recipe specification» | Та же проверка в shapeless-конструкторе |

### Проверено в этом проходе, сознательно не изменено

* `SimpleNamedCodec`/`FMLIndexedMessageToMessageCodec` — дискриминатор уже валидируется диапазоном 0–255 и уникальностью (Preconditions).
* `NetworkRegistry.newChannel` — имя/обработчики уже валидируются (v28 AA4).
* `FluidRegistry.registerFluid` — null-жидкость уже отклоняется WARN+false.
* `ClientCommandHandler.autoComplete` — `charAt(0)` безопасен: вызывающий патч GuiChat передаёт только при длине ≥ 1.
* `HandshakeMessageHandler` — начальное состояние выставляется в `channelActive` раньше чтений (Netty-порядок).
* `ByteBufUtils.readItemStack/readTag` — делегируют ванильному PacketBuffer; NBT-чтение ограничено патчем NBTSizeTracker.

## Тридцать восьмой аудит (v41): AN1–AN2

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AN1 | Усечённый Forge-пакет (DimensionRegister < 8 байт после дискриминатора или обрезанный FluidIdMap) давал сырой IndexOutOfBoundsException из Netty в декодере вместо диагностируемого DecoderException — тот же класс, что закрыт в AB1/AE1 точечно, но не на этом кодеке | `ForgeRuntimeCodec.decodeInto` оборачивает IndexOutOfBoundsException в DecoderException с именем сообщения |
| AN2 | Усечённое handshake-сообщение (ServerHello без overrideDimension, пустой HandshakeAck, обрезанный ModList) — тот же сырой IOOBE в FMLHandshakeCodec | `FMLHandshakeCodec.decodeInto` — та же обёртка в DecoderException с именем сообщения |

### Проверено в этом проходе, сознательно не изменено

* `OreDictionary.registerOreImpl` — null/пустое имя и null-стек уже отклоняются с bigWarning (v15).
* `ProxyInjector` — ошибки загрузки/типа прокси оборачиваются в LoaderException с именем класса и поля.
* `FMLIndexedMessageToMessageCodec` — INBOUNDPACKETTRACKER выставляется в handlerAdded раньше чтений; разыменование в decode безопасно по построению.
* `SimpleIndexedCodec` (модовые сообщения) — контракт fromBytes у модов; обёртка чужих кодеков не навязывается.
* `FMLFolderResourcePack`/`FMLFileResourcePack` — тонкие подклассы ваниллы; граница ресурсов — код мода, не сеть.

## Тридцать девятый аудит (v42): AO1

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AO1 | Double-пути `Property` не были null-safe при null-значении (достижимо через публичный `setValue(null)`): `Double.parseDouble(null)` бросает NPE, а ловился только NumberFormatException — NPE уходил из `getDouble`/`getDouble(default)`, ломал поэлементный пропуск в `getDoubleList`/`isDoubleList` и ронял `isDefault()` на финальном `value.equals(...)` (у int-путей parseInt(null) даёт NFE и ловился; AG3 закрыл только isDoubleValue) | Перехват NPE рядом с NFE во всех double-геттерах/списках; null-значения в ветках типа и финальном сравнении `isDefault()` |

### Проверено в этом проходе, сознательно не изменено

* `SimpleChannelHandlerWrapper` — хендлер null-валидируется конструктором (Preconditions); исключения хендлера идут в ERROR-лог с закрытием канала.
* `EventBus` — сигнатура @SubscribeEvent (один аргумент типа Event) валидируется с понятным IAE при регистрации.
* `ByteBufUtils.readVarInt` — maxSize enforced; writeVarShort — вызывающие передают неотрицательные длины пакетов.
* `FluidIdRegistryMessageHandler` — карты сообщения инициализируются конструктором и дедуплицированы в Y1.
* `GuiConfigEntries.DoubleEntry` — ввод ограничен, парсинг в catch(Throwable) (AE).

## Сороковой аудит (v43): AP1

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AP1 | Публичные запросы `FMLCommonHandler` (`getSide`, `getSavesDirectory`, `getMinecraftServerInstance`) падали NPE до `beginLoading()`: `sidedDelegate` выставляется только в `beginLoading`, а coremod-классы конструируются раньше — в `FMLLaunchHandler.setupHome` при загрузке coremod'ов | Null-guards с корректными для этого окна значениями: сторона — из уже выставленного `FMLLaunchHandler.side`, saves — `<minecraftHome>/saves` через конфиг-каталог, сервер — null (раньше beginLoading его существовать не может) |

### Проверено в этом проходе, сознательно не изменено

* `GameData.injectWorldIDMap` + реестр — сетевые id ограничены maxId реестра (RuntimeException при превышении), отрицательные получают автоназначение; границ OOM нет (BitSet).
* `activateSubstitution` — неизвестные имена сетевых подстановок игнорируются; null-оригинал недостижим при зарегистрированной подстановке.
* Handshake state-машины — диспетчер/IS_LOCAL выставляются конструктором NetworkDispatcher до потока сообщений (AE).
* `getEffectiveSide` — делегата не использует (определение по имени потока).

## Сорок первый аудит (v44): AQ1–AQ2

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AQ1 | `ChestGenHooks.removeItem(null)` падал NPE на `item.isItemEqual` при непустом списке содержимого категории | Null-аргумент игнорируется в начале метода, как у соседних unregister-путей реестров |
| AQ2 | `addItem(null)` клал null-элемент в содержимое категории: падение откладывалось до генерации сундуков, где `getItems` разыменовывал `orig.theItemId` без проверки — NPE в worldgen вместо отказа при добавлении; тот же NPE давало содержимое с null-стеком | Null добавляемый элемент отклоняется в `addItem`; `getItems` пропускает записи с null-содержимым/стеком |

### Проверено в этом проходе, сознательно не изменено

* `FMLNetworkHandler.checkModList` — карты вызывающих не-null по построению (handshake-сообщения, bindServerListData; AG/AH).
* `ChestGenHooks.getInfo` — неизвестная/нулевая категория автосоздаётся (HashMap допускает null-ключ).
* `FMLCommonHandler` lifecycle-методы с делегатом (`handleServerStarted`, `onServerStart`) — вызываются только после beginLoading по построению жизненного цикла.
* `NetworkDispatcher`/`FMLHandshakeClientState` — FML_DISPATCHER/IS_LOCAL выставляются конструктором до потока сообщений (AE).

## Сорок второй аудит (v45): AR1

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AR1 | Усечённый пакет канала FML|FML (CompleteHandshake/OpenGui/EntitySpawn/EntityAdjust с обрезанной частью после дискриминатора) давал сырой IndexOutOfBoundsException из Netty в `FMLRuntimeCodec.decodeInto` — третий кодек семейства, не покрытый AN1/AN2 | Тот же перехват в DecoderException с именем сообщения в `FMLRuntimeCodec.decodeInto` |

### Проверено в этом проходе, сознательно не изменено

* `OpenGuiHandler` — null-игрок и отсутствие контейнера уже обработаны с WARN (Haswell-правки до этого прохода).
* `EntitySpawnHandler`/`lookupModSpawn` — неизвестный modId/typeId даёт понятный RuntimeException; null-контейнер в lookup guard'ится.
* `ObjectHolderRegistry` — сканирование ванильных Items/Blocks с пробросом исключений по построению.
* `ModClassLoader` — делегирует RelaunchClassLoader, контракты ClassLoader.
* `FMLCommonHandler.showGuiScreen/queryUser` — все вызывающие работают после beginLoading по построению жизненного цикла.

## Сорок третий аудит (v46): AS1–AS2

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AS1 | `GameRegistry.addShapedRecipe/addShapelessRecipe` с null-результатом клали рецепт с null-выходом в ванильный список: падение откладывалось до первого совпадения в крафте (NPE на `getCraftingResult`) вместо отказа при регистрации | Null-результат → IAE на границе GameRegistry, как в ore-рецептах (AM1) |
| AS2 | `GameRegistry.addRecipe((IRecipe) null)` клал null в список рецептов: NPE на любом подборе рецепта в CraftingManager.findMatchingRecipe | Null-рецепт → IAE в точке регистрации |

### Проверено в этом проходе, сознательно не изменено

* `GameRegistry.addSmelting` — ванильный FurnaceRecipes хранит null-результат, а печь null-результат штатно трактует как «нет плавки».
* `FMLRuntimeCodec` — усечения пакетов FML|FML теперь обёрнуты в DecoderException (AR1); SimpleIndexedCodec модовых сообщений — контракт fromBytes у модов (AN).
* `GameRegistry.registerBlock/registerItem` — null-объект ловится общим catch с LoaderException (AE).

## Сорок четвёртый аудит (v47): AT1

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AT1 | Публичные конструкторы `BlockEvent.PlaceEvent`/`MultiPlaceEvent` падали криптично на null-входах: `blockSnapshot.x` в super-вызове, `player.getCurrentEquippedItem()`, `blockSnapshots.get(0)` и `ImmutableList.copyOf(null)` при пустом/null списке — IndexOutOfBounds/NullPointer вместо понятной ошибки конструирования события | Статические проверки в super-вызове и теле: snapshot не null, игрок не null, список непуст — IllegalArgumentException с причиной на месте конструирования |

### Проверено в этом проходе, сознательно не изменено

* `GuiMessageDialog.initGui` — `buttonList.get(0)` гарантирован суперклассом GuiDisconnected (ровно одна кнопка).
* `VersionParser.parseVersionReference` — размер частей проверяется до индексации (AD5).
* `MarkerTransformer` — размер строки проверяется с именем линии в исключении.
* `FluidRegistry.initFluidIDs` — единственный вызывающий передаёт карты из сообщения (инициализированы конструктором); null-default'ы внутри уже обрабатываются с ERROR.
* `ForgeEventFactory.onPlayerMultiBlockPlace` — вызывается только при size > 1 (ForgeHooks).

## Сорок пятый аудит (v48): AU1

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AU1 | `Loader` запросы по `namedMods` падали NPE в окне до `loadMods()`: карта создаётся только внутри loadMods, а `isModLoaded` разыменовывал её первым операндом (проверка modController из AJ1 стояла второй и была недостижима при null-карте), `getIndexedModList()` делал `ImmutableMap.copyOf(null)`, `runtimeDisableMod` — `namedMods.get` | Null-guards по `namedMods`: isModLoaded → false без карты, getIndexedModList → пустая ImmutableMap, runtimeDisableMod → существующий путь «неизвестный мод» |

### Проверено в этом проходе, сознательно не изменено

* `FMLNetworkHandler.openGui/checkModList` — null-пути уже обработаны (AB/AG/AH).
* `FluidRegistry.initFluidIDs` — единственный вызывающий передаёт инициализированные карты сообщения.
* `ServerToClientConnectionEstablishedHandler` — тонкий триггер отправки FluidIdMap при установлении соединения.
* `ModAccessTransformer.addJar` — вызывающие из CoreModManager передают открытые JarFile; файл AT-строк обрабатывает проверяемый processATFile (AL).
* `OreDictionary.itemMatches/getOreID(ItemStack)` — null-гард'ы уже стоят.

## Сорок шестой аудит (v49): AV1–AV2

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AV1 | `VillagerRegistry` регистрация null-хендлеров: creation-хендлер падал криптичным NPE на `getComponentClass()`, trade-хендлер мог встать в multimap и падать отложенно в `manageVillagerTrades` при спавне жителя этого типа | Null-хендлер → IAE при регистрации в обоих методах; цикл manageVillagerTrades пропускает null-записи |
| AV2 | `addExtraVillageComponents` добавлял null PieceWeight от хендлера в список компонентов деревни — отложенный NPE при генерации деревни вместо пропуска записи с диагностикой | Null-вес пропускается с WARN об имени хендлера |

### Проверено в этом проходе, сознательно не изменено

* `Loader.getCrashInformation` — null-guard мод-контроллера уже стоит (безопасна до setup).
* `FMLCommonHandler` exitLatch/handleServerStopped — null-безопасны (AP1 закрыл getMinecraftServerInstance).
* `FMLDeobfuscatingRemapper.loadSrgData` — длина частей SRG-строк проверяется по типам с WARN.
* `DimensionManager.getProvider/getProviderType` — незарегистрированное измерение: понятный IAE/null по контракту.

## Сорок седьмой аудит (v50): AW1–AW2

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AW1 | `EntityRegistry.registerModEntity` с неизвестным mod-объектом (или null) падал NPE на `mc.getModId()` внутри try — ловился только IllegalArgumentException дублей, поэтому регистрация падала криптично вместо понятной ошибки; null-класс/имя давали отложенные падения | Проверки на границе: null-класс/имя и неизвестный контейнер → IAE с указанием передать экземпляр мода; та же проверка класса/имени в registerGlobalEntityID |
| AW2 | `EntityRegistry.addSpawn` с null-классом сущности или null-биомом в varargs: null-класс откладывал падение до спавна в мире, null-биом ронял регистрацию NPE на `getSpawnableList` | Null-класс/биом → IAE в точке регистрации |

### Проверено в этом проходе, сознательно не изменено

* `NetworkDispatcher.get/allocAndSet` — manager приходит от ванильных патчей сети (не null по построению); внутренняя объектная модель жизненного цикла.
* `OreDictionary.itemMatches` — null-пары уже обрабатываются сравнением ссылок.
* `FMLDeobfuscatingRemapper` SRG-парсинг — длины частей строк проверяются по типам с WARN.

## Сорок восьмой аудит (v51): AX1–AX4

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AX1 | `DungeonHooks.addDungeonMob(null, rarity)` падал NPE на `name.equals(mob.type)` в цикле поиска; `removeDungeonMob(null)` — тот же NPE; публичный конструктор `DungeonMob` принимал null-тип, и `equals` падал на `type.equals(...)` | Null-имя в addDungeonMob → IAE (как rarity<=0 в том же методе); removeDungeonMob(null) → 0 («не найден»); конструктор DungeonMob отклоняет null-тип IAE, equals null-безопасен; getRandomDungeonMob(null rand) → IAE |
| AX2 | `FishingHooks.addFish/addJunk/addTreasure(null)` клали null в списки добычи — падение откладывалось до `getRandomFishable` при рыбалке; `removeFish/removeJunk/removeTreasure(null)` падали NPE на `test.apply` | Null-элемент при регистрации и null-предикат при удалении → IAE на границе; getRandomFishable(null rand) → IAE |
| AX3 | `BiomeManager.removeBiome/getBiomes/isTypeListModded(null type)` падали NPE на `type.ordinal()` — в отличие от уже guard-нутого addBiome; `addStrongholdBiome/addSpawnBiome(null)` клали null в списки с отложенным падением при генерации крепости и выборе спавн-биома; конструктор `BiomeEntry` принимал null-биом, разыменование в GenLayerBiome падало при генерации мира | Null-тип: removeBiome молча выходит, getBiomes возвращает null («нет списка», как для отсутствующего типа), isTypeListModded — false; null-биом в add/removeStronghold/Spawn игнорируется (как addVillageBiome); конструктор BiomeEntry отклоняет null-биом IAE |
| AX4 | Публичный `BiomeDictionary.makeBestGuess(null)` падал NPE на `biome.theBiomeDecorator`, хотя все остальные публичные методы класса null-безопасны, а внутренний checkRegistration null отсекает | Ранний return при null-биоме в начале makeBestGuess |

### Проверено в этом проходе, сознательно не изменено

* `BiomeDictionary` прочие публичные методы (`registerBiomeType`, `getTypesForBiome`, `areBiomesEquivalent`, `isBiomeOfType`, `getBiomesForType`, `Type.getType`) уже null-безопасны/IAE по контракту.
* `BiomeManager.BiomeType.getType(null)` уже бросает IAE; `addVillageBiome/removeVillageBiome` уже игнорируют null.
* Внутренние вызывающие DungeonHooks/FishingHooks (патчи WorldGenDungeons и EntityFishHook) передают не-null rand; статические списки ванильной добычи непусты по построению.

## Сорок девятый аудит (v52): AY1–AY4

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AY1 | `ForgeChunkManager.requestPlayerTicket` с null-миром падал криптичным NPE внутри `getTickets` (MapMaker-карта не допускает null-ключ) — в отличие от `requestTicket`, где null-мир штатно логируется ERROR и возвращает null; `ticketCountAvailableFor(mod, null world)` — тот же NPE; `putDormantChunk(null chunk)` падал на `chunk.worldObj`, `fetchDormantChunk(null world)` — на null-ключе кэша | requestPlayerTicket проверяет мир как requestTicket (ERROR + null); ticketCountAvailableFor при null-мире возвращает 0; put/fetchDormantChunk при null — no-op/null |
| AY2 | `LanguageRegistry`: `injectLanguage` с null-картой падал NPE на `putAll`; `loadLocalization(URL null, ...)` — NPE на `openStream` (ловится только IOException); `addStringLocalization` с null-ключом/значением — NPE Hashtable.put; `addNameForObject` на ItemStack с null-предметом — NPE на `getItem().getUnlocalizedName`; `loadLanguagesFor(null container)` — NPE | Null-карта в injectLanguage игнорируется; null URL логируется ERROR и возвращается; null key/value → IAE; ItemStack без предмета → существующий IAE «Illegal object for naming»; null container → return |
| AY3 | `ObfuscationReflectionHelper.remapFieldNames(null className / null fieldNames)` падал NPE на `replace`/`length`; `get/setPrivateValue` с null-классом падал NPE на `classToAccess.getName()` при ремаппе и в catch-блоках, маскируя исходную UnableToFind/UnableToAccess ошибку | IAE на null className/fieldNames в remapFieldNames и на null classToAccess во всех четырёх get/set вариантах — до обращения к ReflectionHelper |
| AY4 | `MinecraftForge.addGrassSeed(null, ...)` добавлял запись с null-семенем в весовой список ForgeHooks навсегда: `getGrassSeed` такую запись терпит (возвращает null), но запись с весом вечно разбавляет пул и может подавлять дроп семян | Null-семя игнорируется на границе добавления (как ChestGenHooks.addItem) |

### Проверено в этом проходе, сознательно не изменено

* Остальные публичные пути ForgeChunkManager уже guard-нуты: releaseTicket/forceChunk/reorderChunk/unforceChunk игнорируют null ticket/chunk; requestTicket при null-мире — ERROR+null; setForcedChunkLoadingCallback для неизвестного мода — WARN+return; getPersistentChunksFor неизвестного мира — пустой multimap.
* ForgeHooks.getGrassSeed уже null-безопасен для null-seed записей (AY4 — только граница добавления).
* ObfuscationReflectionHelper: null-instance легитимен для статических полей — сознательно не guard-ится.

## Пятидесятый аудит (v53): AZ1–AZ4

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| AZ1 | `AchievementPage.getAchievementPage(int)` по собственному контракту («or null if invalid index») бросал IndexOutOfBoundsException на индексе вне списка; `getTitle` на таком индексе падал следом; `registerAchievementPage(null)` — NPE на `page.getName()`; конструктор принимал null-имя (любой последующий поиск по имени падал NPE) и падал NPE на null-массиве достижений | getAchievementPage(int) возвращает null для индекса вне списка по контракту; getTitle при отсутствующей странице возвращает «Minecraft»; registerAchievementPage(null) и null-имя конструктора → IAE; null-массив/элементы достижений пропускаются |
| AZ2 | `EnumHelper.addEnum` с null enumType/именем/param-массивами или null-картой типов падал NPE (в 4-аргументном варианте — NPE обёрнутый в RuntimeException с null-сообщением из catch) вместо штатного failure-контракта «log severe + return null», на который опираются вызывающие (BiomeDictionary.Type.getType и BiomeManager.BiomeType.getType превращают null в IAE) | Null-аргументы → severe-лог и return null в обоих публичных вариантах addEnum |
| AZ3 | `FluidStack(FluidStack null, amount)` падал криптичным NPE на `stack.getFluid()` вместо штатного IAE конструктора от null-fluid; `writeToNBT(null)` у FluidStack и FluidTank — NPE; `FluidTank.readFromNBT(null)` — NPE на `hasKey` | Копирующий конструктор пропускает null в делегирующий (штатный IAE от null-fluid); writeToNBT при null создаёт новый compound и возвращает его; readFromNBT при null возвращает пустой танк как есть |
| AZ4 | `RotationHelper.rotateVanillaBlock` с null-миром падал NPE на `worldObj.isRemote` в первой же проверке; с null-осью — NPE глубоко в `getRotation(axis)` | Ранний `return false` при null world/axis — «вращение не выполнено», как для клиентского мира |

### Проверено в этом проходе, сознательно не изменено

* `EventBus`: register(null) уже ERROR+return, post(null) — false, unregister(null) — return; конструктор с exception handler защищён Preconditions.
* `FakePlayerFactory`: get/getMinecraft уже бросают IAE на null world/profile; unloadWorld(null) безопасно ничего не делает.
* `FluidContainerRegistry` и `FluidTank.fill/drain`: уже null-guard-нуты (null fluid/data при регистрации — warning+false; null resource при fill — 0; пустой танк при drain — null).
* `RotationHelper.getValidVanillaBlockRotations(null)`: цепочка instanceof/equality безопасно возвращает VALID_DIRECTIONS; внутренняя вызывающая сторона (Block.rotateBlock) всегда передаёт не-null мир и ось.

## Пятьдесят первый аудит (v54): BA1–BA4

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| BA1 | `ForgeDirection.getRotation(null)` падал NPE на `axis.ordinal()`, хотя enum спроектирован вокруг UNKNOWN для невалидных входов (getOrientation возвращает UNKNOWN на id вне диапазона) | Null-ось → UNKNOWN, в том же контракте, что и невалидный id |
| BA2 | `SimpleNetworkWrapper.sendToAll/sendTo/sendToAllAround/sendToDimension/sendToServer` и `getPacketFrom` пропускали null-сообщение в Netty (NPE глубоко в кодеке/канале вместо понятной ошибки); sendTo дополнительно пропускал null-игрока в outbound-атрибуты, sendToAllAround — null-точку | IAE на null message во всех send*/getPacketFrom, на null player в sendTo и null point в sendToAllAround — по образцу уже существующих IAE в registerMessage того же класса |
| BA3 | `OreDictionary.getOreID(null)` создавал настоящую запись словаря с null-именем (`idToName.add(null)`): getOreName для этого id возвращал null вместо «Unknown», а doesOreNameExist(null) после этого врал true; `getOres((Integer) null)` падал NPE на `intValue()` | getOreID(null) возвращает -1 (конвенция класса для невалидных запросов, как getOreID(ItemStack)); getOres(null Integer) возвращает EMPTY_LIST (как getOres(int < 0)) |
| BA4 | `BlockSnapshot`: мировые конструкторы падали NPE на `world.provider` при null-мире; `readFromNBT(null)` — NPE на `tag.getBoolean`; `getCurrentBlock()`/`restore()` разыменовывали transient-поле world напрямую — после десериализации или выгрузки измерения NPE вместо аккуратного false; `restoreToLocation(null world)` — тот же NPE; `writeToNBT(null)` — NPE | Конструкторы → IAE на null world; readFromNBT(null) → null; getCurrentBlock через getWorld() с null-проверкой; restore()/restoreToLocation() при недоступном/null мире возвращают false; writeToNBT(null) → IAE |

### Проверено в этом проходе, сознательно не изменено

* `NetworkRegistry.newChannel` (обе формы) уже бросает RuntimeException на null name/handlers/контейнер, `getChannel` на null возвращает null; `SimpleNetworkWrapper.registerMessage` уже guard-нут IAE на null handler/type/side, конструктор канала делегирует проверку имени в newChannel.
* `OreDictionary.registerOreImpl` уже отклоняет null ore/name с bigWarning+return; `doesOreNameExist(null)` безопасен при отсутствии null-записи (BA3 убирает источник загрязнения).
* `ForgeDirection.getOrientation/getOpposite` уже безопасны для невалидных id (UNKNOWN-контракт).

## Пятьдесят второй аудит (v55): BB1–BB4

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| BB1 | `Configuration.get(...)` с null category падал NPE на `category.toLowerCase` до штатного IAE из getCategory (caseSensitiveCustomCategories по умолчанию false); null key — NPE внутри TreeMap категории на containsKey; все setCategory* имели тот же порядок разыменования; `removeCategory(null)` — NPE; конструктор `Configuration(null file)` — NPE на `file.getAbsolutePath()`; `toString()` безфайлового экземпляра — тот же NPE; массивные get(...) с null defaultValues — NPE на `defaultValues.length` в числовых/булевых делегатах | IAE на null category/key в обеих воронках get и во всех setCategory*; null-массивы приведения → пустой массив в полных делегатах; removeCategory(null) — no-op; конструктор с null-файлом → IAE; toString() без файла возвращает «Configuration[]» |
| BB2 | Конструктор `Fluid(null)` падал NPE на `fluidName.toLowerCase` в первой же строке | IAE на null-имя жидкости до разыменования |
| BB3 | `VersionRange.containsVersion(null)` и `Restriction.containsVersion(null)` падали NPE глубоко в compareTo при null-версии; `matchVersion(null-список)` — NPE на for-each | Null-версия не содержится ни в каком диапазоне (false); null-список в matchVersion → null («ничего не совпало») — те же failure-конвенции, что у createFromVersionSpec(null) → null в этом же классе |
| BB4 | `ChunkCoordComparator(null player)` падал NPE в конструкторе на `entityplayer.posX`; `compare(null, ...)` — NPE на `a.equals(b)` | Конструктор → IAE на null-игрока; compare null-безопасен (null < non-null, оба null равны) |

### Проверено в этом проходе, сознательно не изменено

* `Configuration.getCategory(null)` уже бросает IAE; `hasCategory/hasKey` с null-аргументами безопасны (HashMap.get); скалярные делегаты get() передают в воронку не-null строки.
* `ForgeRuntimeCodec` уже оборачивает усечённые пакеты в DecoderException (тот же паттерн, что AR в FMLRuntimeCodec); отрицательный размер списка в FluidIdMapMessage уже отсекается с ERROR.
* `AsynchronousExecutor`: конструктор уже бросает IAE на null provider; внутренние вызывающие chunk-io передают не-null параметры.

## Пятьдесят третий аудит (v56): BC1–BC3

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| BC1 | `FMLEventChannel.sendToAll/sendTo/sendToAllAround/sendToDimension/sendToServer` пропускали null-пакет (и null-игрока/null-точку в sendTo/sendToAllAround) прямо в Netty-канал — NPE глубоко в outbound-хендлере вместо понятной ошибки на границе; SimpleNetworkWrapper был исправлен в BA2, этот второй публичный send-API остался без проверок | IAE на null packet во всех send*, на null player в sendTo и null point в sendToAllAround — зеркально BA2 |
| BC2 | Конструкторы событий, разыменовывающие аргументы без проверки: `ServerChatEvent` — `player.getGameProfile().getName()`; `PlayerOpenContainerEvent` — `openContainer.canInteractWith(player)`; `ChunkEvent` — `super(chunk.worldObj)`; `LivingSpawnEvent.AllowDespawn` — `entity.worldObj`/posX в аргументах super-вызова. Null-аргумент давал голый NPE вместо понятного IAE (как уже чинилось в AT для BlockEvent) | IAE на null-игрока/профиль, игрока/контейнер, чанк (статический require-хелпер в super-вызове, как AT) и сущность (requireEntity первым аргументом super) |
| BC3 | `ForgeHooks.getGrassSeed(null world)` падал NPE на `world.rand`, хотя метод и так возвращает null при отсутствии семян | Null-мир → null, в существующей конвенции «нет семян» |

### Проверено в этом проходе, сознательно не изменено

* Остальные конструкторы событий (ExplosionEvent, CheckSpawn/SpecialSpawn и др.) только сохраняют аргументы, без разыменования — изменений не требуют.
* `FMLEventChannel.register/unregister` делегируют в EventBus, который уже null-безопасен (AZ).
* Внутренние фабрики передают не-null значения: ForgeHooks.onServerChatEvent — `net.playerEntity`, canInteractWith — `player.openContainer`, патчи Chunk/ChunkProviderClient — `this`/загруженный чанк; BlockTallGrass передаёт в getGrassSeed свой мир.

## Пятьдесят четвёртый аудит (v57): BD1–BD3

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| BD1 | `FMLIndexedMessageToMessageCodec.addDiscriminator(id, null)` падал NPE внутри `ConcurrentHashMap.containsKey(null)` вместо понятного IAE — проверки диапазона дискриминатора и дублей при этом не срабатывали | `Preconditions.checkArgument(type != null)` первой проверкой — IAE с сообщением до обращений к картам |
| BD2 | `ByteBufUtils.writeUTF8String(to, null)` падал NPE на `string.getBytes` | IAE на null-строку до кодирования |
| BD3 | Запросные хелперы ForgeHooks без null-guardов — в отличие от соседних canHarvestBlock/canToolHarvestBlock: `blockStrength(null block/player/world)` падал NPE на `world.getBlockMetadata`/`block.getBlockHardness`/`player.getBreakSpeed`; `isToolEffective(stack, null block)` — NPE на `block.isToolEffective`; `getTotalArmorValue(null player)` — NPE на `player.inventory` | Ранние return по существующим конвенциям класса: 0.0F у blockStrength, false у isToolEffective (null в его существующий guard), 0 у getTotalArmorValue |

### Проверено в этом проходе, сознательно не изменено

* `ForgeHooks.canHarvestBlock/canToolHarvestBlock` уже возвращают false на null block/player/stack.
* `MetadataCollection.from(null stream, ...)` уже возвращает пустую коллекцию (на этот контракт опирается DirectoryDiscoverer).
* `TopologicalSort` — внутренняя утилита сортировки загрузчика (графы строит ModSorter из данных Loader).
* `FMLControlledNamespacedRegistry`: putObject уже бросает осмысленные NPE/IAE на null/пустые имена и null-объекты; getObject/getRaw/containsKey null-толерантны по контракту.

## Пятьдесят пятый аудит (v58): BE1–BE3

| # | Ошибка: что это и что делала | Решение: как исправлено |
|---|---|---|
| BE1 | Точки входа FluidRegistry без null-guardов: `initFluidIDs(null, …)` падал NPE на `newfluidIDs.size()`; `getDefaultFluidName(null)` — Inverse.get давал null-имя, ветка «реестр повреждён» разыменовывала сам null-ключ в логе (`key.getClass().getName()`), и NPE маскировал задуманный IllegalStateException; `writeDefaultFluidList(null)` падал NPE на `forgeData.setTag` | IAE на null-карту и null-тег до разыменования; для null-ключа — тот же IllegalStateException «реестр повреждён» с null-безопасной записью в лог до броска |
| BE2 | `EnumHelper.addEnum(Class[][] map, …)` падал NPE/ArrayIndexOutOfBounds на `lookup[0]` при null- или пустом элементе карты типов, хотя сам null-map обрабатывался грациозно (severe-лог + return null) | Null/пустые записи карты пропускаются в цикле поиска, как и отсутствующий тип |
| BE3 | Утилиты отображения прогресса: `ClassNameUtils.shortName(null)` падал NPE на `clz.getName()`; `ProgressManager.pop(null)` — NPE на `bar.getSteps()` до `bars.remove`; `ProgressBar.step(Class, (String[]) null)` — NPE в `Joiner.join`, а `step((String) null)` на клиенте уходил в `CharMatcher.retainFrom(null)` внутри stripSpecialChars | `shortName(null)` возвращает `"null"` (конвенция String.valueOf для отображаемых имён); `pop(null)` — IAE; null-массив extra трактуется как пустой, null-сообщение — как пустая строка |

### Проверено в этом проходе, сознательно не изменено

* `DimensionManager.loadDimensionDataMap(null)` уже перестраивает карту из зарегистрированных измерений; `createProviderFor` уже логирует null-безопасно и сохраняет исходное исключение.
* `FluidStack`/`FluidTank`/`TileFluidHandler`/`FluidContainerRegistry`/`CertificateHelper`/`UsernameCache` уже guard-нуты (null-стек/ресурс/сертификат/UUID).
* `OreDictionary.registerOre(name, (Item) null)` безопасен: `registerOreImpl` отклоняет стеки с null-item (BA3).
* `ZipperUtil.zip` уже пропускает непрочитываемые каталоги с WARN; `ChunkIOProvider` — внутренняя колбэк-пара AsynchronousExecutor, вызыватели в патчах передают загруженные объекты.

## Версия (v58)

Релиз v58: внутренняя версия `ForgeVersion = 58.0.0.0`, тег и файлы — `v58`
(`HaswellForge-v58.jar`, `HaswellForge-v58-client.jar`, drop-in копия для
GravitLauncher `forge-1.7.10-10.13.4.1614-1.7.10-universal.jar`). Предыдущий
релиз v57 — `ForgeVersion = 57.0.0.0`.

## Оформление релизов (правило)

Все страницы релизов оформляются единообразно по образцу v16/v28
(v28 — последняя страница, целиком выполненная по этому образцу;
страницы v29–v39 приведены к нему ретроспективно):

* название релиза — `HaswellForge - vN`;
* тело — заголовки третьего уровня с разделителями между секциями:

```markdown
### Внесённые изменения

| # | Описание изменений | Коммит |
|---|---|---|
| X1 | … | [коммит](…) |

---

### Установка

* **Обычный Forge-профиль (1.7.10)** — universal jar `HaswellForge-vN.jar`.
* **Чистый клиент 1.7.10** — `HaswellForge-vN-client.jar` (готовый клиент с Haswell-Forge внутри).
* **GravitLauncher** — drop-in файл `forge-1.7.10-10.13.4.1614-1.7.10-universal.jar` по пути `libraries/net/minecraftforge/forge/1.7.10-10.13.4.1614-1.7.10/`.

Внутренняя версия ForgeVersion: N.0.0.0. Подробности: `BUGFIX-AUDIT.md` (раздел «…»).

---

### Содержание

* `HaswellForge-vN.jar` — universal-сборка Forge 10.13.4.1614 с правками Haswell-Forge (внутренняя версия N.0.0.0)
* `HaswellForge-vN-client.jar` — чистый клиент Minecraft 1.7.10 + universal поверх
* `forge-1.7.10-10.13.4.1614-1.7.10-universal.jar` — drop-in копия universal для GravitLauncher
```

Строки таблицы идут без пустых разрывов; в «Содержании» перечисляются фактические
имена файлов конкретного релиза (у v1–v6 — `Haswell-Forge-vN.jar`).
