#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
p=VestaAI-v0.1-source/VestaAI-v0.1/app/src/main/java/com/vesta/ai
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
javac -d "$out" "$p/DialogueMemory.java" "$p/OfflineVestaAdvisor.java" "$p/EngineDtcDecoder.java" tests/DialogueTest.java tests/MemoryArchiveTest.java
java -ea -cp "$out" com.vesta.ai.DialogueTest
java -ea -cp "$out" com.vesta.ai.MemoryArchiveTest
javac -d "$out" "$p/CanBlockScan.java" tests/CanBlockScanTest.java
java -ea -cp "$out" com.vesta.ai.CanBlockScanTest
node tests/test_gateway.mjs

javac -d "$out" "$p/RoadState.java" tests/RoadStateTest.java
java -ea -cp "$out" RoadStateTest
javac -d "$out" "$p/ElmWire.java" tests/ElmWireTest.java
java -ea -cp "$out" com.vesta.ai.ElmWireTest
