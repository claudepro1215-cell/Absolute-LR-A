#!/bin/bash
# Creates and boots a headless Android emulator with the emulated cameras (they publish RAW and manual control).
# Usage: boot.sh API. Needs KVM; used by the CI.
set -e
API=${1:-33}
# LR_EMU_GPU and LR_EMU_MEM change how it draws and how much memory it takes
GPU=${LR_EMU_GPU:-swiftshader_indirect}
MEM=${LR_EMU_MEM:-6144}
IMAGE="system-images;android-$API;google_apis;x86_64"
TOOLS="$ANDROID_HOME/cmdline-tools/latest/bin"
ADB="$ANDROID_HOME/platform-tools/adb"
# avdmanager and the emulator have to agree on where the device lives (on CI runners their defaults differ)
export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p "$ANDROID_AVD_HOME"
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules > /dev/null || true
(sudo udevadm control --reload-rules && sudo udevadm trigger --name-match=kvm) || true # no udev on some machines: tools/ci opens /dev/kvm
yes | "$TOOLS/sdkmanager" --licenses > /dev/null 2>&1 || true
"$TOOLS/sdkmanager" --install emulator platform-tools "$IMAGE" | grep -v "%" | tail -3
echo no | "$TOOLS/avdmanager" create avd -n lr -k "$IMAGE" --device pixel_6 --force > /dev/null
AVD="$ANDROID_AVD_HOME/lr.avd"
{ echo "hw.camera.back=emulated"; echo "hw.camera.front=emulated"; echo "hw.ramSize=$MEM"; echo "disk.dataPartition.size=6G"; echo "vm.heapSize=512"; } >> "$AVD/config.ini"
# a small screen (LR_EMU_LCD=240x480) lets a machine with no GPU draw at a real rhythm
if [ -n "$LR_EMU_LCD" ]; then
    sed -i '/^hw.lcd\./d; /^skin\./d; /^showDeviceFrame/d; /^hw.device\./d' "$AVD/config.ini"
    { echo "hw.lcd.width=${LR_EMU_LCD%x*}"; echo "hw.lcd.height=${LR_EMU_LCD#*x}"; echo "hw.lcd.density=${LR_EMU_DPI:-160}"; echo "skin.dynamic=yes"; } >> "$AVD/config.ini"
fi
"$ANDROID_HOME/emulator/emulator" -accel-check || true
nohup "$ANDROID_HOME/emulator/emulator" -avd lr -no-window -no-audio -no-boot-anim -no-snapshot -gpu $GPU \
    -camera-back emulated -camera-front emulated -memory $MEM -cores 4 > emulator.log 2>&1 &
EMU=$!
fail() { echo "$1"; tail -40 emulator.log; exit 1; }
timeout 240 "$ADB" wait-for-device || fail "el emulador no apareció"
for i in $(seq 1 150); do
    [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
    kill -0 $EMU 2>/dev/null || fail "el emulador se cerró"
    sleep 2
done
[ "$("$ADB" shell getprop sys.boot_completed | tr -d '\r')" = 1 ] || fail "Android no terminó de iniciar"
"$ADB" shell 'settings put secure immersive_mode_confirmations confirmed; svc power stayon true; input keyevent 82'
echo "iniciado en $SECONDS s"
