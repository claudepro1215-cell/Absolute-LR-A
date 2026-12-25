#!/bin/bash
# Creates and boots a headless Android emulator. Usage: boot.sh API. Needs KVM; used by the CI.
set -e
API=${1:-34}
IMAGE="system-images;android-$API;google_apis;x86_64"
TOOLS="$ANDROID_HOME/cmdline-tools/latest/bin"
ADB="$ANDROID_HOME/platform-tools/adb"
export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p "$ANDROID_AVD_HOME"
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules > /dev/null
sudo udevadm control --reload-rules && sudo udevadm trigger --name-match=kvm
yes | "$TOOLS/sdkmanager" --licenses > /dev/null 2>&1 || true
"$TOOLS/sdkmanager" --install emulator platform-tools "$IMAGE" | grep -v "%" | tail -3
if [ ! -f "$ANDROID_AVD_HOME/lr.avd/config.ini" ]; then # a second call only starts it again, with what was installed
echo no | "$TOOLS/avdmanager" create avd -n lr -k "$IMAGE" --device pixel_6 --force > /dev/null
{ echo "hw.ramSize=8192"; echo "disk.dataPartition.size=12G"; echo "hw.lcd.width=1280"; echo "hw.lcd.height=720"; echo "hw.lcd.density=240"; echo "hw.initialOrientation=landscape"; echo "hw.keyboard=yes"; } >> "$ANDROID_AVD_HOME/lr.avd/config.ini"
fi
nohup "$ANDROID_HOME/emulator/emulator" -avd lr -no-window -no-audio -no-boot-anim -no-snapshot -gpu ${GPU:-swiftshader_indirect} $EMU_ARGS -memory 8192 -cores 4 >> emulator.log 2>&1 &
EMU=$!
fail() { echo "$1"; tail -40 emulator.log; exit 1; }
timeout 240 "$ADB" wait-for-device || fail "el emulador no apareció"
for i in $(seq 1 150); do
    [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
    kill -0 $EMU 2>/dev/null || fail "el emulador se cerró"
    sleep 2
done
[ "$("$ADB" shell getprop sys.boot_completed | tr -d '\r')" = 1 ] || fail "Android no terminó de iniciar"
"$ADB" shell 'settings put secure immersive_mode_confirmations confirmed; svc power stayon true; input keyevent 82; settings put system screen_off_timeout 1800000; settings put global hide_error_dialogs 1'
echo "iniciado en $SECONDS s"
