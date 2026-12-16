#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
core=melonDS-android-lib/src
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
bin=$tmp/check
enet=$PWD/app/src/main/cpp/enet
# Link the real MPInterface factory, including its unused LAN backend.
(
    cd "$tmp"
    gcc -I"$enet/include" -DHAS_SOCKLEN_T -DHAS_FCNTL -DHAS_POLL -DHAS_INET_PTON -DHAS_INET_NTOP \
        -c "$enet"/{callbacks,compress,host,list,packet,peer,protocol,unix}.c
)
g++ -std=c++20 -pthread -O1 -g -no-pie -fsanitize=address,undefined -fno-sanitize-recover=all \
    -I"$core" -Iapp/src/main/cpp -I"$enet/include" tests/local_mp.cpp "$core"/net/{MPInterface,LocalMP,LAN}.cpp "$tmp"/*.o -o "$bin"
timeout 30 "$bin"
g++ -std=c++20 -pthread -O1 -g -no-pie -fsanitize=address,undefined -fno-sanitize-recover=all \
    -I"$core" -Iapp/src/main/cpp tests/save_isolation.cpp app/src/main/cpp/SaveManager.cpp -o "$bin"
timeout 30 "$bin"
