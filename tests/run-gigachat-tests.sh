#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
p=VestaAI-v0.1-source/VestaAI-v0.1/app/src/main/java/com/vesta/ai
jar="${1:?Path to org.json jar required}"
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
javac -cp "$jar" -d "$out" "$p/GigaChatClient.java" "$p/DeepSeekGatewayClient.java" "$p/OfflineVestaAdvisor.java" "$p/EngineDtcDecoder.java" tests/GigaChatTest.java
java -ea -cp "$out:$jar" com.vesta.ai.GigaChatTest
