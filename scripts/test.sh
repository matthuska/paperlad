#!/usr/bin/env bash
# Runs the unit tests (and, with --previews, records the Roborazzi screenshots)
# in two phases so Gradle and the Robolectric test JVM never need much RAM at
# the same time: compile with the normal Gradle heap, then run the tests from
# a slim Gradle process. Run via `pixi run test` / `pixi run previews`.
set -euo pipefail

task=testDebugUnitTest
if [ "${1:-}" = "--previews" ]; then task=recordRoborazziDebug; fi

./gradlew compileDebugUnitTestKotlin
./gradlew -Dorg.gradle.jvmargs="-Xmx512m -XX:MaxMetaspaceSize=384m" "$task"

if [ "$task" = recordRoborazziDebug ]; then ls app/build/outputs/roborazzi/*.png; fi
