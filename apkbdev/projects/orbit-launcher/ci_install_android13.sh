#!/usr/bin/env bash
# Solo para un runner efímero con un AVD nuevo. Nunca usar un teléfono conectado.
set -euo pipefail
: "${ANDROID_HOME:?}" "${RUNNER_TEMP:?}"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
image='system-images;android-33;google_apis;x86_64'
sdkmanager "$image" "emulator" "platform-tools" > "$RUNNER_TEMP/colibri-sdk.log"
avdmanager create avd -n colibri_api33 -k "$image" <<< no
if [[ ! -w /dev/kvm ]]; then
    sudo chown "$(id -u)" /dev/kvm
fi
adb start-server
device=(adb -s emulator-5554)
emulator -avd colibri_api33 -port 5554 -no-window -no-audio -no-snapshot -no-boot-anim \
    -gpu software -memory 2048 -cores 2 > "$RUNNER_TEMP/colibri-emulator.log" 2>&1 &
emulator_pid=$!
trap 'kill "$emulator_pid" 2>/dev/null || true' EXIT
for i in {1..120}; do
    if ! kill -0 "$emulator_pid" 2>/dev/null; then
        tail -60 "$RUNNER_TEMP/colibri-emulator.log"
        exit 1
    fi
    if [[ "$(timeout 4 "${device[@]}" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
    sleep 2
done
[[ "$("${device[@]}" shell getprop ro.build.version.sdk | tr -d '\r')" == 33 ]]
[[ "$("${device[@]}" shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]
"${device[@]}" shell input keyevent KEYCODE_MENU

# Probar sin -t, sin reemplazar paquetes y sin conceder permisos automáticamente.
pkg=com.archmoba.colibri.am
apk=apkbdev/dist/orbit-launcher/Colibri-AM.apk
"${device[@]}" install --no-streaming "$apk"
"${device[@]}" shell pm path "$pkg"
"${device[@]}" shell am start -W -a android.intent.action.MAIN \
    -c android.intent.category.LAUNCHER -n "$pkg/com.archmoba.colibri.MainActivity"
sleep 3
"${device[@]}" shell pidof "$pkg"
echo "COLIBRI_AM_API33_INSTALL_LAUNCH_OK"
