#!/usr/bin/env bash
# Brings the runtime layer of Fold Craft Launcher at the pinned commit, applies upstream/patches in order and
# lays the result out in engine/upstream/. Nothing it fetches is committed to this repository.
set -euo pipefail
cd "$(dirname "$0")"
source <(grep -E '^(repo|commit)=' fcl.lock)
OUT=../engine/upstream
STAMP="$commit $(cat patches/*.patch sync.sh | sha256sum | cut -d' ' -f1)"
if [ -f "$OUT/.stamp" ] && [ "$(cat "$OUT/.stamp")" = "$STAMP" ]; then echo "motor al día: $commit"; exit 0; fi

if [ "$(git -C checkout rev-parse HEAD 2>/dev/null || true)" != "$commit" ]; then
  rm -rf checkout && mkdir checkout
  git -C checkout init -q
  git -C checkout remote add origin "$repo"
  git -C checkout config extensions.partialClone origin
  git -C checkout sparse-checkout set --no-cone \
    /LICENSE /FCL/libs/ /FCL/src/main/jni/ /FCL/src/main/jniLibs/ /FCL/src/main/jreAssets/ \
    /FCL/src/main/assets/app_runtime/ /FCL/src/main/assets/game/ \
    /FCL/src/main/java/org/libsdl/ /FCL/src/main/java/org/lwjgl/ /FCL/src/main/java/com/oracle/ \
    /FCL/src/main/java/com/tungsten/fclauncher/ /FCL/src/main/java/com/tungsten/fcl/game/sdl/
  git -C checkout fetch -q --depth 1 --filter=blob:none origin "$commit"
  git -C checkout checkout -q FETCH_HEAD
fi
[ "$(git -C checkout rev-parse HEAD)" = "$commit" ] || { echo "el commit no coincide con fcl.lock"; exit 1; }
git -C checkout checkout -q -f HEAD && git -C checkout clean -fdq
for p in patches/*.patch; do git -C checkout apply --whitespace=nowarn "../$p"; echo "parche: $(basename "$p")"; done

S=checkout/FCL/src/main
rm -rf "$OUT" && mkdir -p "$OUT/java" "$OUT/assets/app_runtime" "$OUT/assets/game" "$OUT/jre"
cp -r "$S/jni" "$OUT/jni"
cp -r "$S/jniLibs" "$OUT/jniLibs"
# Prebuilt renderers and LWJGL come as AARs with nothing but native libraries and licences inside.
# libglxshim.so is left out: the one built from source replaces it, as in upstream's own APK.
for aar in checkout/FCL/libs/*.aar; do
  unzip -qo "$aar" 'jni/*' -d "$OUT/aar" -x '*/libglxshim.so' 2>/dev/null || [ $? = 11 ]
  unzip -qo "$aar" 'assets/*' -d "$OUT" 2>/dev/null || [ $? = 11 ]
done
cp -r "$OUT/aar/jni/." "$OUT/jniLibs/" && rm -rf "$OUT/aar"
cp -r "$S/assets/app_runtime/." "$OUT/assets/app_runtime/"
cp "$S/assets/game/MioLibPatcher.jar" "$S/assets/game/MioLaunchWrapper.jar" "$OUT/assets/game/"
cp -r "$S/jreAssets/app_runtime/java/." "$OUT/jre/"
# Only the classes the native code talks to; the launcher, its interface and HMCL's core stay out.
J="$S/java"
for f in org/lwjgl/glfw/CallbackBridge.java com/oracle/dalvik/VMLauncher.java com/tungsten/fclauncher/CriticalNativeTest.java \
         com/tungsten/fcl/game/sdl/SdlBridge.kt com/tungsten/fcl/game/sdl/DirectGamepadEnableHandler.java \
         com/tungsten/fclauncher/keycodes/EfficientAndroidLWJGLKeycode.java \
         com/tungsten/fclauncher/keycodes/FCLKeycodes.java \
         com/tungsten/fclauncher/keycodes/LwjglGlfwKeycode.java \
         com/tungsten/fclauncher/keycodes/LwjglKeycodeMap.java; do
  install -D -m644 "$J/$f" "$OUT/java/$f"
done
mkdir -p "$OUT/java/org/libsdl" && cp -r "$J/org/libsdl/app" "$OUT/java/org/libsdl/app"
echo "$STAMP" > "$OUT/.stamp"
echo "motor listo: $commit"
