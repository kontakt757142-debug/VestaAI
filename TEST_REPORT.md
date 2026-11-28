# Vesta AI 1.4.0 — Digital Cockpit
Проверено локально: `bash tests/run-tests.sh` — PASS 9 dialogue assertions; PASS memory archive (restore, recall, limit, erase); PASS CAN parser/whitelist/restore; PASS 4 gateway checks. JDK JavacTask.parse: синтаксис всех 16 Java-файлов проверен (не проверка типов Android). XML и YAML разобраны. Сравнение с архивом 1.3.0: GigaChatClient.java, network_security_config.xml, ElmConnection.java, ElmProtocol.java, CanBlockScan.java, VehicleLogDb.java, SecureStore.java, DialogueMemory.java и база знаний не изменены; в рабочем процессе CI изменено только имя артефакта.

Изменения: MainActivity.java (реальная компоновка и привязка существующих действий, приборы и графики), 6 графических ресурсов (иллюстрация и 5 векторных иконок), версия Gradle/манифест сборки и документация. Данные на приборной панели не симулируются. Статус облака означает готовность клиента по последнему известному результату, не непрерывную проверку сети. UI-графики не подменяют SQLite и не создают исторические данные. Шкалы приборов — диапазоны визуализации, не заводские нормы.

Не выполнены: Android Gradle compile (SDK отсутствует), Android UI instrumentation, визуальный тест на POCO, GigaChat JSON transport (предусмотрен в CI), реальные TLS/API и диагностика на автомобиле. APK необходимо собрать в Actions. Полноценное чтение всех блоков, новые PID, напоминания и вычисление срока ТО, фоновый wake-word не реализованы. Мокапы послужили визуальным ориентиром; точное совпадение с ними не заявляется.

## 1.5.0
Dialogue (9), memory, CAN and gateway (4) tests passed. XML/YAML parsed. Android compilation and actual RuVoice synthesis not tested.
