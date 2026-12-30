Haswell-Forge (форк Minecraft Forge 10.13.4.1614 для Minecraft 1.7.10)
Актуальный релиз: v12, внутренняя версия 12.0.0.0
Полное описание и логотип: README.md в репозитории
https://github.com/Max-Haswell/Haswell-Forge

ЧТО ЭТО
Haswell-Forge - это ванильный Forge 10.13.4.1614 с исправлениями безопасности
и ошибок. Он ставится вместо forge-1.7.10-10.13.4.1614-1.7.10-universal.jar,
моды пересобирать не нужно: modid, имена классов и API сохранены.

ЧЕМ ОТЛИЧАЕТСЯ ОТ ВАНИЛЬНОГО FORGE 10.13.4.1614
- Log4j 2.3.1 вместо уязвимого 2.0-beta9 (совместим с Java 6, JNDI выключен
  по умолчанию).
- Автопроверка обновлений Forge удалена полностью: нет запросов к
  files.minecraftforge.net, нет параметра disableVersionCheck в forge.cfg,
  нет уведомлений в главном меню.
- Сертификаты и загрузки сборки по HTTPS больше не роняют запуск при
  технических сбоях.
- Пять аудитов кода (B1-B12, C1-C9, D1-D10, E1-E12): закрытие потоков,
  locale-независимый парсинг, потокобезопасность сети, устойчивость к битым
  конфигам/SRG/AccessTransformer/сейвам/OBJ- и Techne-моделям, корректные
  equals/hashCode, исправленные off-by-one и проверки дублей.
- Готовые сборки: universal jar, готовый клиент 1.7.10 с Forge из коробки
  и drop-in файл для GravitLauncher с точным ванильным именем.
- Автоматическая сборка на GitHub Actions и публикация релизов;
  ванильный проект не поддерживается с 2016 года.

УСТАНОВКА
- GravitLauncher: заменить libraries/net/minecraftforge/forge/
  1.7.10-10.13.4.1614-1.7.10/forge-1.7.10-10.13.4.1614-1.7.10-universal.jar
  на приложенный drop-in файл из релиза.
- Обычный Forge-профиль: использовать HaswellForge-v12.jar (universal).
- Чистый клиент 1.7.10: HaswellForge-v12-client.jar (двойной клик, нужна
  Java 8).

ТРЕБОВАНИЯ
Minecraft 1.7.10, Java 6+ (рантайм). Сборка проекта - JDK 8:
./gradlew setupDevWorkspace

ДОКУМЕНТАЦИЯ
- SECURITY.md - изменения безопасности по релизам
- BUGFIX-AUDIT.md - аудиты кода: находки и решения
- CORE-INTEGRATION.md - интеграция обновлений в HaswellCore-Java27
