#!/usr/bin/env bash
# Installs the Android SDK command-line tools and the packages needed to build
# paperlad into .devenv/android-sdk. Run via `pixi run setup` (which sets ANDROID_HOME).
set -euo pipefail

: "${ANDROID_HOME:?run this via 'pixi run setup'}"

CMDLINE_TOOLS_ZIP="commandlinetools-linux-17093898_latest.zip"
CMDLINE_TOOLS_SHA1="004febf4fc1c08a429c3a8bb9811ce5b48c69652"

if [ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]; then
    echo ">> Downloading Android command-line tools"
    tmp=$(mktemp -d)
    trap 'rm -rf "$tmp"' EXIT
    curl -fL --progress-bar -o "$tmp/tools.zip" "https://dl.google.com/android/repository/$CMDLINE_TOOLS_ZIP"
    echo "$CMDLINE_TOOLS_SHA1  $tmp/tools.zip" | sha1sum -c -
    unzip -q "$tmp/tools.zip" -d "$tmp"
    mkdir -p "$ANDROID_HOME/cmdline-tools"
    rm -rf "$ANDROID_HOME/cmdline-tools/latest"
    mv "$tmp/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
fi

echo ">> Accepting SDK licenses"
yes | sdkmanager --licenses > /dev/null || true

echo ">> Installing SDK packages"
# Gradle downloads any further packages it needs (e.g. build-tools) on first build.
sdkmanager --install "platform-tools" "platforms;android-37.2"

# Tell Gradle where the SDK is (local.properties is git-ignored).
echo "sdk.dir=$ANDROID_HOME" > local.properties

echo ">> Android SDK ready in $ANDROID_HOME"
