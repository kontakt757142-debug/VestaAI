## 1.7.1
Локально выполнен tests/run-tests.sh: PASS dialogue, memory, CAN, gateway, RoadState. Компиляция Android, GigaChat mock и физический ELM327 не проверены в этом обновлении. Настройка адресного фильтра и flow control — гипотеза, не подтверждённая автомобилем.

# 1.7.0 — actual local checks
Executed `bash tests/run-tests.sh` successfully: 9 dialogue assertions, memory archive, 4 gateway checks, 5 RoadState checks, CAN parser/whitelist/restore (including multi-frame reassembly, bad sequence, incomplete frame, DTC format, OBD pending/permanent, BCM candidate decoding, status flags, profile addresses, forbidden commands).
Android SDK and Gradle unavailable locally. Full APK compile and real vehicle transport not tested. No live GigaChat test performed. Existing GigaChat, TLS configuration, TTS initialization, vehicle rendering and database retained; MainActivity changed only for diagnostic UI, reporting, version and cloud report filtering. CAN responses requiring different framing, diagnostic sessions, physical buses or incompatible adapter may remain unreadable. Buffer limits and timeouts may interrupt scan; do not infer missing modules.
