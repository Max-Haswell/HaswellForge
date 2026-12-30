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

## Версия (v5)

Релиз v5: внутренняя версия `ForgeVersion = 5.0.0.0`, тег и файлы — `v5`
(`Haswell-Forge-v5.jar`, `Haswell-Forge-v5-client.jar`, drop-in копия для
GravitLauncher `forge-1.7.10-10.13.4.1614-1.7.10-universal.jar`).
