#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
core=melonDS-android-lib/src
bin=$(mktemp)
trap 'rm -f "$bin"' EXIT
g++ -std=c++20 -pthread -O1 -g -no-pie -fsanitize=address,undefined -fno-sanitize-recover=all \
    -I"$core" -Iapp/src/main/cpp tests/local_mp.cpp "$core/net/LocalMP.cpp" -o "$bin"
timeout 30 "$bin"
g++ -std=c++20 -pthread -O1 -g -no-pie -fsanitize=address,undefined -fno-sanitize-recover=all \
    -I"$core" -Iapp/src/main/cpp tests/save_isolation.cpp app/src/main/cpp/SaveManager.cpp -o "$bin"
timeout 30 "$bin"
