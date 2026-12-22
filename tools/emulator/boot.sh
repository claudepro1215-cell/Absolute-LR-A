#!/bin/bash
# Creates and boots a headless Android emulator with the emulated cameras (they publish RAW and manual control).
# Usage: boot.sh API. Needs KVM; used by the CI.
set -e
API=${1:-33}
IMAGE="system-images;android-$API;google_apis;x86_64"
TOOLS="$ANDROID_HOME/cmdline-tools/latest/bin"
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules > /dev/null
sudo udevadm control --reload-rules && sudo udevadm trigger --name-match=kvm
yes | "$TOOLS/sdkmanager" --licenses > /dev/null 2>&1 || true
"$TOOLS/sdkmanager" --install emulator platform-tools "$IMAGE" | grep -v "%" | tail -3
echo no | "$TOOLS/avdmanager" create avd -n lr -k "$IMAGE" --device pixel_6 --force > /dev/null
AVD="${ANDROID_AVD_HOME:-$HOME/.android/avd}/lr.avd"
[ -d "$AVD" ] || AVD="$HOME/.config/.android/avd/lr.avd"
{ echo "hw.camera.back=emulated"; echo "hw.camera.front=emulated"; echo "hw.ramSize=6144"; echo "disk.dataPartition.size=8G"; echo "vm.heapSize=512"; } >> "$AVD/config.ini"
nohup "$ANDROID_HOME/emulator/emulator" -avd lr -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect \
    -camera-back emulated -camera-front emulated -memory 6144 -cores 4 > emulator.log 2>&1 &
"$ANDROID_HOME/platform-tools/adb" wait-for-device
for i in $(seq 1 120); do
    [ "$("$ANDROID_HOME/platform-tools/adb" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
    sleep 2
done
"$ANDROID_HOME/platform-tools/adb" shell getprop sys.boot_completed | grep -q 1
"$ANDROID_HOME/platform-tools/adb" shell 'settings put global window_animation_scale 1; settings put secure immersive_mode_confirmations confirmed; svc power stayon true; input keyevent 82'
