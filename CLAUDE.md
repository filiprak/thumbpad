# Thumbpad: rules for working in this repo

Use an Android phone as a wireless touchpad for a Linux or Windows PC. Two apps in one Gradle
build: the Android app (Jetpack Compose) and the PC receiver (Compose Multiplatform Desktop),
sharing protocol/crypto code (`:core`) and the design system (`:design` + `ui-kit/`).

## Build & test

The toolchain lives in the home dir (no system Java):

```bash
export JAVA_HOME=$(ls -d ~/.jdks/jdk-21*) ANDROID_HOME=~/Android/Sdk
./gradlew :core:test :desktop:test :android:testDebugUnitTest   # all unit tests
./gradlew :android:assembleDebug        # android/build/outputs/apk/debug/android-debug.apk
./gradlew :android:assembleRelease      # R8-minified, signed with the release key if available
./gradlew :desktop:run                  # run the PC app from source (updates are off)
./gradlew :desktop:packageDeb           # .deb (then packaging/linux/patch-deb.sh, see CI)
./gradlew :desktop:packageMsi           # .msi (Windows only)
./gradlew :core:devServer --args=10.0.2.2   # headless PC stand-in that logs events
```

`:desktop:test` renders the main window states offscreen to `desktop/build/screenshots/`
(`ScreenshotTest`): look at them after UI changes.

Testing the phone app without a PC app or camera: start an emulator, run `:core:devServer`
(prints `PAIRING_URI ...`), then `adb shell am start -a android.intent.action.VIEW -d "<uri>"`
pairs the app with it (the emulator reaches the host at 10.0.2.2); `adb shell input swipe/tap`
on the pad and watch the server log. Stop the emulator and server afterwards.

Always run the unit tests and build both apps after changes, plus `:android:assembleRelease`
after touching dependencies (R8 rules). Keep the build **warning-free** (no deprecated APIs).

### Signing & CI

- Android release key lives **outside the repo** in `~/.android-keys/thumbpad/`
  (`keystore.properties` with storeFile/storePassword/keyAlias/keyPassword). Never commit
  keystores or passwords; never print the passwords. Losing the key means installed apps can't
  update, so it must stay backed up. `android/build.gradle.kts` signs from CI env vars
  (`THUMBPAD_KEYSTORE_FILE`, `THUMBPAD_KEYSTORE_PASSWORD`, `THUMBPAD_KEY_ALIAS`,
  `THUMBPAD_KEY_PASSWORD`), else that file, else the debug key.
- `.github/workflows/build.yml`: unit tests on every push/PR. For `v*` tags, or when `VERSION` is
  higher than the version of the published "latest" release, it also builds `thumbpad.apk`
  (ubuntu), `thumbpad-linux-amd64.deb` (ubuntu, patched by `packaging/linux/patch-deb.sh`) and
  `thumbpad-windows-x64.msi` (windows), then a push to `main` moves the `latest` tag and replaces
  the assets of the rolling **"latest"** pre-release titled `Latest build (<version>)`; a `v*`
  tag (must be `v` + `VERSION`) makes a permanent release.
- Both updaters (`core/update/Updater`, used by `android/update/AndroidUpdater` and
  `desktop/update/DesktopUpdater`) read that release (see `release.json` below): version from the
  title, assets by name. **Keep the title format and the three asset names stable**; public URLs
  `https://github.com/filiprak/thumbpad/releases/download/latest/<asset>` are linked from the
  README and website. CI also uploads `release.json` (title + assets with SHA-256, in the API's
  format): the updaters read it first, since the API allows only 60 requests/hour per IP.
- Nothing is published without the keystore secret (a debug-signed APK can't update a
  release-signed install). Repo secrets: `THUMBPAD_KEYSTORE_BASE64`,
  `THUMBPAD_KEYSTORE_PASSWORD`, `THUMBPAD_KEY_ALIAS`, `THUMBPAD_KEY_PASSWORD`.
- The MSI `upgradeUuid` in `desktop/build.gradle.kts` must never change (it ties new installers to
  installed copies). The Windows install is per-user so updates need no admin rights.
- Linux updates install the .deb via `pkexec apt-get install`, then relaunch the app.

## Scope (do not expand without the user asking)

- Pointer: move, click (left/right/middle), scroll (both axes; one finger along the right edge),
  drag. Keyboard: text from the phone's keyboard plus editing and arrow keys. Controls: volume
  up/down/mute, sleep and shut down (confirmed on the phone), web shortcuts (http/https
  addresses saved on the phone, opened in the PC's default browser), copying the PC's selected
  text to the phone's clipboard (on request, Ctrl+C on the PC), listing the PC's paired Bluetooth
  devices and connecting/disconnecting them (Windows: audio devices only). No other media keys,
  file transfer, phone-to-PC clipboard, Bluetooth pairing or screen mirroring.
- Phone: Android 10+ (minSdk 29), target/compile SDK 37. PC: Linux (Debian/Ubuntu .deb,
  X11 and Wayland via uinput) and Windows 10+ (x64). No macOS build.
- Discovery: mDNS (`_thumbpad._udp`) + addresses from the QR code + last known address.
  Pairing: QR code only (or the same `thumbpad://pair` link opened from the camera app).
  Transport: encrypted UDP. These were the user's choices; ask before changing any of them.
- No accounts, no cloud relay, no analytics.

## Architecture

```
design/   Tokens (colors, spacing, radii, sizes, type, motion), Glyphs: pure Kotlin, the only raw values
ui-kit/   shared Compose source (not a module): theme/ (ThumbpadTheme, ThumbpadIcons), components/
core/     crypto/   X25519 KeyPair, Noise IK / IKpsk1 (IkHandshake), helpers
          protocol/ Protocol constants, Wire (outer packets), Message (payloads), ReplayWindow,
                    TransportSession (seal/open DATA), ReliableSender/Receiver (buttons, keys,
                    text, power, links, copy, Bluetooth; clipboard text and Bluetooth devices
                    back), WebUrl (which addresses may be opened), Bluetooth (device types)
          pairing/  PairingOffer (QR URI)
          net/      ThumbpadServer (PC side, InputSink + TrustStore), ThumbpadClient (phone side)
          update/   AppVersion (semver → versionCode), Updater (release.json or GitHub API,
                    download + SHA-256)
android/  touchpad/ GestureDetector, KeyboardRelay (pure, tested), KeyCaptureView (IME → PC)
          discovery/ NsdDiscovery (NsdManager)
          data/ PhoneStore (identity, paired PCs, settings, web shortcuts in SharedPreferences)
          update/ AndroidUpdater   ui/state/ AppViewModel (navigation stack, session), UpdateViewModel
          ui/screens/ Home, Scan (CameraX + ZXing), Touchpad, Settings, AppRoot
desktop/  input/ InputInjector: LinuxUinputInjector (JNA ioctl, LinuxKeymap), WindowsInjector
                 (SendInput), AwtRobotInjector (fallback), UinputAccess (pkexec udev rule)
          system/ PowerControl (sleep / shut down), Browser (opens web shortcuts),
                  Clipboard (reads text: wl-paste on Wayland, else AWT),
                  Bluetooth (BlueZ via busctl; Win32 Bluetooth API)
          net/ MdnsAdvertiser (JmDNS), LocalNetwork   store/ DesktopStore (identity, phones.json)
          update/ DesktopUpdater   DesktopController (state + actions)
          ui/ MainScreen, PairingDialog, TrayMenu (native-look tray menu)
          Main.kt (window, tray, single instance)
packaging/linux/  udev rule + patch-deb.sh (also adds Recommends: wl-clipboard)
docs/     GitHub Pages site
```

Flow: phone scans QR → `ThumbpadClient` (with pairing secret) → `PAIR_INIT` → `ThumbpadServer`
trusts the phone key → session. Touches → `GestureDetector` → client → coalesced UDP packets →
server → `InputSink` (OS injector). Typing: phone keyboard → `KeyCaptureView` → `KeyboardRelay`
→ client (reliable `Key`/`Text`) → injector. See `PROTOCOL.md`.

## Security rules

- Read `PROTOCOL.md` before touching `core/crypto`, `core/protocol` or `core/net`; update it in
  the same commit when the protocol changes, and bump `Protocol.VERSION` on wire changes.
- `NoiseTest` checks the official cacophony vectors: they must keep passing unchanged.
- Never accept input from an unauthenticated packet; never log keys, secrets or pairing URIs
  (except the dev server). mDNS data is only a hint.
- Private keys stay in private storage (desktop files 0600; Android prefs, `allowBackup=false`).

## UI / design system rules

Read `DESIGN.md`. In short:
- Raw colors / dp / sp only in `design/` (`Tokens.kt`). Elsewhere use `ThumbpadTheme.*`.
- Screens are built from `ui-kit` components; add a component there when a pattern repeats
  in either app. `ui-kit` code must compile for both apps (Android and desktop Compose).
- Dark only; the mint accent marks active/connected/primary action only.
- Composables are stateless; state lives in ViewModels (Android) / `DesktopController`.

## Tests

Unit-test pure logic where a bug would be costly or subtle: crypto (vectors), packets, replay,
reliability, pairing URIs, release parsing, gestures. `LoopbackTest` runs phone and PC over real
localhost UDP. Keep network-dependent (internet) tests out of the suite.

## Versioning

[Semantic Versioning](https://semver.org): `VERSION` at the repo root (`MAJOR.MINOR.PATCH`,
nothing else), shared by both apps. Android derives
`versionCode = major * 1_000_000 + minor * 1_000 + patch` (`android/build.gradle.kts`, kept in
step with `core/update/AppVersion.kt`), so minor and patch stay ≤ 999; MSI also needs
major/minor ≤ 255.

A higher `VERSION` is what makes CI build and publish, so **bump `VERSION` only when a commit
changes a shipped app** (code, resources, manifest, dependencies, packaging), in that same commit,
by its Conventional Commit type: breaking (`!`) → major; `feat` → minor; anything else (`fix`,
`perf`, `refactor`, `build`, ...) → patch. **Don't bump** for `docs`, `ci`, `test`, `chore` or
`style` commits. Several bumping commits in a row each bump once from the previous one.

## Commits

[Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/):

```
<type>(<optional scope>): <summary> [(<new version>)]
```

- Types: `feat`, `fix`, `perf`, `refactor`, `test`, `docs`, `style`, `build`, `ci`, `chore`.
- Scopes: `android`, `desktop`, `core`, `protocol`, `crypto`, `pairing`, `discovery`, `input`,
  `update`, `ui`, `design`, `deps`, `packaging`, `site`.
- Summary: imperative, lowercase, no trailing period, ≤ 72 chars including the version suffix,
  which ends it when the commit bumps `VERSION` (`fix(input): release buttons on timeout (0.3.1)`).
- One logical change per commit; build and tests pass at every commit. Never commit build
  outputs, `local.properties`, keystores or secrets.
- Commit directly on `main` (no feature branches) and push to `origin` when the work is
  finished, without asking first.

## README & website

Two public faces must describe the apps the same way: `README.md` and `docs/` (GitHub Pages,
branch `main`, folder `/docs`, `https://filiprak.github.io/thumbpad/`): `index.html` (meta
description, Open Graph, JSON-LD `SoftwareApplication` + `FAQPage`), `sitemap.xml`,
`robots.txt`, `og-image.png` (1200×630), icons, `.nojekyll`. Plain HTML/CSS, no build step, no
external scripts, fonts or trackers.

When a change affects what they say (features, gestures, platforms, requirements, install or
update steps, download URLs, security claims, license), update **both** in the same commit:
keep the feature list, FAQ answers and JSON-LD consistent; new screenshots go in
`docs/screenshots/` (regenerate `og-image.png` if the hero changes); bump `<lastmod>` in
`docs/sitemap.xml`. Only claim what the apps do. The page follows `DESIGN.md` colors; check it
renders on desktop and mobile widths (headless Chrome `--screenshot`).

**Every release** (each commit that bumps `VERSION`) brings README, `docs/` and the screenshots up
to date in that same commit, even when the change seems minor: reread both against the apps,
retake the screenshot of every screen that looks different (Android: emulator with fresh app
data, `adb shell pm clear`, paired with `:core:devServer --args="10.0.2.2 Home PC"`; desktop:
`ScreenshotTest` output in `desktop/build/screenshots/`), saved as JPEG at the existing sizes
(540×1200 phone, 520×760 desktop), and regenerate `og-image.png` from the page's hero.

**Anonymous example data only** in README, `docs/`, screenshots and the test data that renders
them: generic names (`Home PC`, `home-pc`, `Pixel 9`), example private addresses
(`192.168.1.20`), fake fingerprints. Never real user, host or device names, real IP addresses,
keys, pairing codes or QR codes, email addresses or tokens. Look at every image before
committing (a home screen can list a real PC found over mDNS; a status bar can show
notifications) and save images without metadata (EXIF).

## Licensing

**GPL-3.0** (`LICENSE`). Dependencies: BouncyCastle (MIT), JNA (Apache-2.0/LGPL), JmDNS,
ZXing, CameraX, Compose (Apache-2.0).
