#!/usr/bin/env bash
# Renders the Compose screens on the JVM (Roborazzi + Robolectric) into
# app/build/outputs/roborazzi/. Compiles first, then stops the big Gradle
# daemon and renders with a small one, so the Robolectric JVM fits in RAM.
set -euo pipefail
./gradlew compileDebugUnitTestKotlin
./gradlew --stop > /dev/null
./gradlew -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=384m" recordRoborazziDebug
./gradlew --stop > /dev/null
ls app/build/outputs/roborazzi/*.png
