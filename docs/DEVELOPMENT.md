# Developing paperlad

Notes for building, signing and releasing paperlad. For using the app, see the
[README](../README.md).

## Building

### With pixi (recommended)

[pixi](https://pixi.sh) provides JDK 17, and `pixi run setup` installs the
Android SDK into `.devenv/` inside the project, so nothing is installed
system-wide.

```bash
pixi run setup       # once: Android SDK into .devenv/, writes local.properties
pixi run build       # debug APK → app/build/outputs/apk/debug/
pixi run test        # unit tests
pixi run previews    # render the screens on the JVM → app/build/outputs/roborazzi/
pixi run release     # release APK (debug-signed unless a keystore is set up)
```

With a device or emulator:

```bash
pixi run emulator    # API 35 emulator with Google Play (created on first run)
pixi run install     # install and start the debug build
pixi run screenshot  # save a screenshot to screenshots/
```

Notes:

- **Debug builds sit next to the release.** The debug build is
  `io.github.matthuska.paperlad.debug`, labelled "paperlad dev", so it can be
  installed alongside the Obtainium release.
- **The emulator needs KVM and plenty of RAM.** It uses about 3 GB. Don't run
  it at the same time as a Gradle build on a small machine. Its camera isn't
  useful, so test scanning with the scanner's gallery import and a test image
  pushed to the emulator (`adb push page.jpg /sdcard/Pictures/`).
- **Gradle is tuned for low-memory machines** (see `gradle.properties`).
  `pixi run test` compiles first, then runs the tests from a slim Gradle
  process.

### With plain Gradle

You need JDK 17 and the Android SDK (`ANDROID_HOME`, or `sdk.dir` in
`local.properties`):

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

### Versioning

- `versionCode` is the number of commits (`git rev-list --count HEAD`).
- `versionName` is `0.1.<versionCode>`.
- The short commit hash is shown in Settings → About.

Builds need the full git history (CI checks out with `fetch-depth: 0`).

## Signing

Every build of `main` is signed with the same key, so updates install over the
previous version. Obtainium refuses updates whose signature changed.

`app/build.gradle.kts` reads a `keystore.properties` file from the path in
`$SIGNING_PROPERTIES`, or else `~/.config/paperlad/keystore.properties`:

```properties
storeFile=/home/you/.config/paperlad/paperlad.keystore
storePassword=…
keyAlias=paperlad
keyPassword=…
```

Without it, release builds are signed with the debug key, and Gradle prints a
warning.

### Create the release key (once)

```bash
mkdir -p ~/.config/paperlad
keytool -genkeypair -v -storetype PKCS12 \
  -keystore ~/.config/paperlad/paperlad.keystore \
  -alias paperlad -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=paperlad"
```

Keep a backup of the keystore and its password. Without them, a new key means
uninstalling the app and reinstalling it.

### Give the key to CI

```bash
base64 -w0 ~/.config/paperlad/paperlad.keystore | gh secret set KEYSTORE_BASE64 -R matthuska/paperlad
gh secret set KEYSTORE_PASSWORD -R matthuska/paperlad   # prompts for the password
```

CI uses the keystore password as the key password too, which is how PKCS12
keystores work.

## CI and releases

`.github/workflows/build.yml` runs on every push and pull request:

1. Runs the unit tests and builds the release APK, uploaded as a workflow
   artifact. Test reports are uploaded on failure.
2. Signs with the release key from the repository secrets. Builds of `main`
   fail without them; other branches fall back to the debug key.
3. On a push to `main`, publishes a release `v0.1.<build>` titled
   `Build <n> (<sha>)` with `paperlad.apk` attached, then deletes releases (and
   their tags) beyond the newest 10.

## Project layout

```
app/src/main/java/io/github/matthuska/paperlad/
├── PaperladApp.kt, AppContainer.kt   app start-up and manual dependency wiring
├── MainActivity.kt                   hosts the Compose UI; takes scan and share requests
├── data/api/        PaperlessApi: typed REST client (OkHttp + kotlinx.serialization)
├── data/settings/   server URL + token (DataStore)
├── data/uploads/    upload queue: Room table, pending files, WorkManager jobs
├── work/            upload and "did Paperless add it?" workers, with their retry policies
├── scan/            ML Kit document scanner launcher
├── quick/           Quick Settings tile, launcher shortcut, incoming intents
├── notifications/   upload notifications
└── ui/              Compose screens (Material 3): scan/uploads, settings
```
