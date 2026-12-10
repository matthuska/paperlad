#!/usr/bin/env bash
# Saves a screenshot of the connected emulator/device to screenshots/.
# Run via `pixi run screenshot`.
set -euo pipefail
mkdir -p screenshots
out="screenshots/$(date +%Y%m%d-%H%M%S).png"
adb exec-out screencap -p > "$out"
echo "$out"
