#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
export src=$PWD/melonDS-android-lib/src
export obj=${1:-$(mktemp -d)}
mkdir -p "$obj"
cd "$src"
export flags="${HOST_OPT:--O2} -fwrapv -DJIT_ENABLED -DARCHITECTURE_x86_64 -I. -Iteakra/include -I$obj -Wno-invalid-offsetof"
sed -E 's/\$\{[^}]*\}/0/g' version.h.in >"$obj/version.h"
(
 sed -n '5,80p;103,114p;125,136p' CMakeLists.txt | grep -oE '[a-zA-Z0-9_/-]+\.(cpp|c|S)\b'
 sed -n '1,34p' teakra/src/CMakeLists.txt |grep -oE '[a-z_0-9]+\.cpp'|sed 's:^:teakra/src/:'
 echo net/LocalMP.cpp
) | xargs -P4 -n1 bash -c '
  f=$1; o=$obj/${f//\//_}.o
  if [[ ! -f $o || $f -nt $o ]]; then
    case $f in
      *.cpp) g++ -std=c++17 $flags -c "$f" -o "$o";;
      *) gcc -O2 -I. -c "$f" -o "$o";;
    esac
  fi' _
cd - >/dev/null
g++ -fno-access-control -std=c++17 $flags -I"$src" -Iapp/src/main/cpp -pthread tests/dual_core.cpp "$obj"/*.o -o "$obj/dual"
timeout 120 "$obj/dual"
