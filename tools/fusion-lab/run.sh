#!/bin/sh
# Builds and runs the LR Fusion 2 tests on the host. SAN=1 → ASan + UBSan (used by CI); TSAN=1 → thread sanitizer.
set -e
cd "$(dirname "$0")/../.."
OUT=${T:-/tmp/lr-fusion-tests}
mkdir -p "$OUT"
FLAGS="-O3 -march=native -ffast-math"
[ -n "$SAN" ] && FLAGS="-O1 -g -fsanitize=address,undefined -fno-sanitize-recover=undefined -fno-omit-frame-pointer"
[ -n "$TSAN" ] && FLAGS="-O1 -g -fsanitize=thread"
${CXX:-g++} -std=c++17 $FLAGS -Wall -Wextra -pthread tools/fusion-lab/fusion_test.cpp apps/camera/src/main/cpp/fusion/*.cpp -o "$OUT/fusion_test"
"$OUT/fusion_test"
