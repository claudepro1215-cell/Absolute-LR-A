#!/bin/sh
# Builds the host runner. SAN=1 adds AddressSanitizer + UBSan.
set -e
cd "$(dirname "$0")"
SRC=../../apps/camera/src/main/cpp/raw
FLAGS="-std=c++17 -O2 -pthread -Wall -Wextra -Wno-unused-parameter"
if [ "$SAN" = 1 ]; then FLAGS="$FLAGS -O1 -g -fsanitize=address,undefined -fno-omit-frame-pointer"; fi
g++ $FLAGS run_raw.cpp $SRC/lr_raw_merge.cpp $SRC/lr_raw_render.cpp -o run_raw${SAN:+_san}
