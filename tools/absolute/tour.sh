#!/usr/bin/env bash
# Walks an installed APK on the emulator boot.sh left running, in Spanish, keeping what each page shows.
# Usage: tour.sh APK STEPS, with STEPS a file of lines: `tap X Y`, `text T`, `swipe X1 Y1 X2 Y2`, `wait S`, `shot NAME`,
# `shots NAME EVERY TIMES`.
ADB="$ANDROID_HOME/platform-tools/adb"; ID=dev.absolutelr.game; mkdir -p out
shot() { "$ADB" exec-out screencap -p > "out/$1.png"; echo "$(date +%T) captura $1"; }
echo "# Recorrido · corrida ${GITHUB_RUN_NUMBER} · $(basename "$1")"
"$ADB" install -g "$1" || exit 1
"$ADB" shell appops set $ID MANAGE_EXTERNAL_STORAGE allow
"$ADB" shell cmd locale set-app-locales $ID --locales es-AR
"$ADB" logcat -c
"$ADB" shell monkey -p $ID -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
while read -r what a b c d; do
  case "$what" in
    tap) "$ADB" shell input tap "$a" "$b" < /dev/null; sleep 2 ;;
    text) "$ADB" shell input text "$a" < /dev/null; sleep 1 ;;
    swipe) "$ADB" shell input swipe "$a" "$b" "$c" "$d" 400 < /dev/null; sleep 2 ;;
    key) "$ADB" shell input keyevent "$a" < /dev/null; sleep 1 ;;
    wait) sleep "$a" ;;
    shot) shot "$a" ;;
    shots) for i in $(seq 1 "$c"); do sleep "$b"; shot "$a-$i"; done ;;
  esac
done < "$2"
pid=$("$ADB" shell pidof $ID); [ -n "$pid" ] && echo "abierta: proceso $pid" || echo "NO QUEDÓ ABIERTA"
echo "## Caídas"; "$ADB" logcat -d -b crash | tail -40
echo "## Registro del juego"; "$ADB" shell 'ls -R /sdcard/AbsoluteLR/logs | head -20; for f in /sdcard/AbsoluteLR/logs/latest.log /sdcard/AbsoluteLR/logs/launcher/latest.log; do echo "== $f"; tail -n 120 $f; done' 2>/dev/null
echo "## logcat"; "$ADB" logcat -d | grep -E " starling: | RustStdoutStderr|panick" | tail -120
