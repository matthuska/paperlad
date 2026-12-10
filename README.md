# paperlad

An Android app for a self-hosted [Paperless-ngx](https://docs.paperless-ngx.com/) server.
Tap **Scan**, let Google's ML Kit document scanner capture one or more pages,
and the PDF goes straight to Paperless. No cloud storage in between.

**The name:** paperless → paper lass → paper lad.

## Features

- Document scanning with Google's ML Kit scanner: edge detection, cleanup,
  multiple pages, and importing from the gallery.
- Optional title before uploading.
- Uploads run in the background (Android WorkManager). They wait for a
  network connection, retry with growing delays when the server is
  unreachable (for example when Tailscale is down), and survive the app being
  closed or the phone restarting.
- PDFs are kept in app-private storage until Paperless has them.
- A list of recent uploads with their status, plus notifications for
  successes and failures.
- Settings for the server URL and API token, a **Test connection** button, and
  version/build/commit info.

The phone needs Google Play services, which provides the scanner.

## Install with Obtainium

paperlad isn't on the Play Store. Every push to `main` publishes a signed APK
as a GitHub release, and [Obtainium](https://github.com/ImranR98/Obtainium)
installs and updates it from there.

1. In Obtainium, tap **Add App** and enter `https://github.com/matthuska/paperlad`.
2. Leave the defaults and tap **Add**, then **Install**.

No special settings are needed. Each build has its own release tag
`v0.1.<build>`, which matches the app's version name `0.1.<build>`, so
Obtainium can tell when there's a newer build. Only the newest 10 releases are
kept.

**While the repository is private,** Obtainium needs a GitHub token to see it:

1. On GitHub, go to **Settings → Developer settings → Personal access tokens →
   Fine-grained tokens → Generate new token**.
2. Under *Repository access*, choose **Only select repositories** and pick
   `matthuska/paperlad`. Under *Permissions → Repository permissions*, set
   **Contents** to **Read-only**.
3. In Obtainium, open **Settings**, find the GitHub source, and paste the token
   into its personal access token field.

## Set up the app

### Create a Paperless API token

1. Open the Paperless web UI.
2. Click your user name (top right) → **My Profile**.
3. Next to **API Auth Token**, click the circular-arrow button to create (or
   re-create) a token, and copy it.

Re-creating the token invalidates the old one, including the one in paperlad.

### Connect paperlad

Open **Settings** in paperlad, enter the server URL and the token, tap
**Test connection**, then **Save**.

- Include the scheme: `https://paperless.example.org` or
  `http://paperless.<tailnet>.ts.net:8000`.
- Plain `http://` is only allowed to Tailscale MagicDNS names (`*.ts.net`).
  Tailscale already encrypts that traffic. Use the full MagicDNS name, not a
  `100.x.y.z` address.
- A reverse-proxy path such as `https://example.org/paperless/` works too.

## Build it yourself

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
├── MainActivity.kt                   hosts the Compose UI
├── data/api/        PaperlessApi: typed REST client (OkHttp + kotlinx.serialization)
├── data/settings/   server URL + token (DataStore)
├── data/uploads/    upload queue: Room table, pending PDFs, WorkManager jobs
├── work/            UploadWorker and its retry policy
├── scan/            ML Kit document scanner launcher
├── notifications/   upload notifications
└── ui/              Compose screens (Material 3): scan/uploads, settings
```
