#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
javac -d "$out" app/src/main/java/com/fliptune/player/AutoCoverPolicy.java tests/AutoCoverPolicyTest.java
java -cp "$out" com.fliptune.player.AutoCoverPolicyTest
