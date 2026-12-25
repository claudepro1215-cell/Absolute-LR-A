#!/usr/bin/env bash
# Installs an APK on the emulator boot.sh left running, opens it and keeps what it showed. Usage: open.sh APK
ADB="$ANDROID_HOME/platform-tools/adb"; ID=dev.absolutelr.game; mkdir -p out
shot() { "$ADB" exec-out screencap -p > "out/$1.png"; echo "captura $1: $(stat -c %s "out/$1.png") bytes"; }
echo "# ARM64 en Android que traduce ARM · corrida ${GITHUB_RUN_NUMBER} · ${GITHUB_SHA}"
echo "arquitecturas que acepta: $("$ADB" shell getprop ro.product.cpu.abilist)"
"$ADB" install -g "$1" || exit 1
"$ADB" shell appops set $ID MANAGE_EXTERNAL_STORAGE allow
"$ADB" shell dumpsys package $ID | grep -E "versionName|primaryCpuAbi" | head -3
"$ADB" shell cmd locale set-app-locales $ID --locales es-AR
"$ADB" logcat -c
"$ADB" shell monkey -p $ID -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
for t in 10 20 40 60; do sleep $([ $t = 10 ] && echo 10 || echo 15); shot "abierta-$t"; done
pid=$("$ADB" shell pidof $ID); [ -n "$pid" ] && echo "abierta: proceso $pid" || echo "NO QUEDÓ ABIERTA"
echo "## Caídas"; "$ADB" logcat -d -b crash | tail -40
echo "## Registro del juego"; "$ADB" shell 'tail -n 80 /sdcard/AbsoluteLR/logs/latest.log' 2>/dev/null
echo "## logcat"; "$ADB" logcat -d | grep -iE "starling|sunrise|absolutelr|wgpu|vulkan|panick" | tail -60
