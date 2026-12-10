#!/usr/bin/env bash
# Starts the paperlad test emulator (API 35, Google Play image so the ML Kit
# document scanner gets current Play services). Creates it on first run.
# Runs in the background and returns once Android has booted.
# Run via `pixi run emulator`.
set -euo pipefail

: "${ANDROID_HOME:?run this via 'pixi run emulator'}"

AVD_NAME="paperlad_api35"
IMAGE="system-images;android-35;google_apis_playstore;x86_64"
LOG="$ANDROID_USER_HOME/emulator.log"

if adb devices | grep -q '^emulator-'; then
    echo ">> An emulator is already running."
    exit 0
fi

if [ ! -d "$ANDROID_HOME/system-images/android-35/google_apis_playstore/x86_64" ]; then
    echo ">> Installing emulator and system image (one-off, ~1.5 GB)"
    yes | sdkmanager --licenses > /dev/null || true
    sdkmanager --install "emulator" "$IMAGE"
fi

if ! avdmanager list avd -c | grep -qx "$AVD_NAME"; then
    echo ">> Creating AVD $AVD_NAME"
    echo no | avdmanager create avd --name "$AVD_NAME" --package "$IMAGE" --device "pixel_6"
fi

# The emulator and a Gradle daemon don't both fit in RAM on a small box.
echo ">> Stopping Gradle daemons to free memory"
./gradlew --stop > /dev/null 2>&1 || true

window_args=()
if [ -z "${DISPLAY:-}" ] && [ -z "${WAYLAND_DISPLAY:-}" ]; then
    window_args=(-no-window)
fi

# X11/NSS/PulseAudio libraries come from the pixi environment (see pixi.toml).
export LD_LIBRARY_PATH="${CONDA_PREFIX:?}/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"

mkdir -p "$(dirname "$LOG")"
echo ">> Starting emulator (log: $LOG)"
nohup emulator -avd "$AVD_NAME" "${window_args[@]}" \
    -memory 1536 -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot-save \
    > "$LOG" 2>&1 &
emulator_pid=$!

echo ">> Waiting for boot"
until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do
    if ! kill -0 "$emulator_pid" 2>/dev/null; then
        echo "!! Emulator exited during boot; last log lines:" >&2
        tail -20 "$LOG" >&2
        exit 1
    fi
    sleep 3
done
echo ">> Emulator ready. Stop it with: adb emu kill"
