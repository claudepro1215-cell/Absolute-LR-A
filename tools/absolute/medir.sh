#!/usr/bin/env bash
# Times the shader pack translator on real packs, before and after, and under other compiler settings.
set -euo pipefail
ROOT=$PWD; W=$(mktemp -d); git clone -q --depth 1 https://github.com/ComplementaryDevelopment/ComplementaryReimagined "$W/Complementary"
for u in javiergcim/MakeUpUltraFast sixthsurge/photon X0nk/Bliss-Shader Eldeston/Super-Duper-Vanilla starling-client/starling-visuals jbritain/glimmer-shaders; do git clone -q --depth 1 "https://github.com/$u" "$W/$(basename $u)"; done
# The loader before programs were translated ahead, with this commit's report.
base=$(git log --format=%H --grep='se traducen antes y en varios hilos' -1)^
git worktree add -q "$W/base" "$base"
cp crates/sunrise-shaders/examples/pack_report.rs "$W/base/crates/sunrise-shaders/examples/"
build() { (cd "$1"; shift; CARGO_TARGET_DIR="$ROOT/target" cargo build -q -p sunrise-shaders --example pack_report "$@"); }
export CARGO_PROFILE_FAST_INCREMENTAL=false
build "$W/base" --profile fast; cp target/fast/examples/pack_report "$W/antes"
build "$ROOT" --profile fast; cp target/fast/examples/pack_report "$W/ahora"
build "$ROOT" --profile release; cp target/release/examples/pack_report "$W/lto"
RUSTFLAGS="-C target-cpu=cortex-a78" build "$ROOT" --profile release; cp target/release/examples/pack_report "$W/lto-a78"
python3 tools/absolute/medir.py "$W" > medir.md; cat medir.md
