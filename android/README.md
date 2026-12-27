# AskHuman Android Client

Native Android companion app for AskHuman built with Kotlin 2.2, Jetpack Compose, and Material 3, delivering full feature and wire-protocol parity with the iOS client (`ios/AskHuman` + `ios/Packages/AskHumanKit`).

## Stack & Targets

| Component | Version / Setting |
|---|---|
| Application ID | `com.naituw.humaninloop.android` |
| Kotlin / Compose | Kotlin `2.2.10`, Compose BOM `2025.12.01` (Material 3) |
| Build toolchain | Gradle `8.13` wrapper (`./gradlew`), AGP `8.13.2`, JDK 17/21 |
| Android SDK | `minSdk = 26`, `targetSdk = 35`, `compileSdk = 36` |
| Crypto / Transport | BouncyCastle `1.83` (pure JVM), HiveMQ MQTT Client `1.4.2` (MQTT 3.1.1 TLS/WSS) |
| QR Scanning | CameraX `1.4.2` + ZXing Core `3.5.4` (works on GMS and AOSP/non-GMS devices) |

## 17-Module Architecture

Dependency flow is strictly acyclic from Tier 0 up to Tier 3:

- **Tier 0 — Pure JVM (`org.jetbrains.kotlin.jvm`, JVM 17, verified against shared `ios/Fixtures/`)**
  - `:core-crypto` — X25519 key agreement, HKDF-SHA256, IETF ChaCha20-Poly1305 (12-byte nonce), 6-digit SAS derivation, base32 IDs.
  - `:core-protocol` — Wire v1 JSON/binary (`0xA1` + raw DEFLATE, `0x01` blob frames), envelopes (`kid=0`/`kid=1`, AAD), `PreviewLimits`, generated `SessionMarkVocab`.
  - `:core-markdown` — `PreviewLine`, `TodoRef`, `LinkPolicy`, `InlineSpacing`, `MarkdownBlocks`, `MarkdownHtml`, `MarkdownNotes`, `MarkdownParser`, `WideBlockHeuristic`, `FindMatcher`.
  - `:core-store` — `Vault`, `LocalStore`, `DraftStore`, `AssetCache`, `HtmlBlockCache`, `TrafficLedger` (30-day rolling + monthly), `TrafficReminder`, `PushDecryptor`.
  - `:core-transport` — `HiveMqBrokerClient` (TLS 8883 / WSS 8084 `/mqtt`), `ManagedBrokerConnection`, `SelfEchoProbe`, `PublishRateLimiter`, `LoopbackBroker`.
  - `:core-engine` — `PhoneEngine` (MQTT lifecycle, E2EE session state, multi-chunk upload rolling 4-chunk ACK, HTML block dedup, outbox idempotency), `AppStore`, `TodosStore`, `RequestPageProjection` (Session Page Folding), `SessionTitleTimeline`.
  - `:core-mock` — Full in-memory `MockBackend` with 17 deterministic `MockScenario` presets for Demo Mode and UI tests.
- **Tier 1 — Android Foundation (`com.android.library`)**
  - `:core-android` — `AndroidKeystoreSecretStore` (AES-256-GCM in `noBackupFilesDir`), `AndroidConnectivityMonitor`, `AndroidBiometricGate`, `QrScannerView` (CameraX + ZXing), `MediaAttachmentHelper`, `ImageDownscaler`, `ExternalFileOpener` (`FileProvider`).
  - `:core-design` — `AskHumanTheme` (Light/Dark tokens), `AdaptiveSplitLayout` (compact stack / narrow overlay / wide tiled), `AgentBadge`, `SessionMarkChip` (24 monochrome vector icons + 10 equal-luminance colors), `DeviceIconRegistry`, `ArrivalSceneHost`, `SyncTitle`, `AwayStrip`, `InAppBanner`, `SentPill`, `FindBar`, `NativeMarkdownView`, generated EN + `zh-CN` string resources.
  - `:core-webview` — Shared `WebMarkdownView` (automatically bundles `ios/AskHuman/Resources/WebMarkdown` and `HtmlAnnotator` via `WebViewAssetLoader`), `AnnotatingAndroidWebView`, `HtmlSandboxViewer`, `ImageAnnotationOverlay`, `ImageGalleryViewer`, `WideBlockViewerDialog` (dynamic landscape unlock), `PdfViewerComposable`.
- **Tier 2 — Feature Modules (`com.android.library` + Compose)**
  - `:feature-inbox` — `InboxScreen`, `InboxRow` (Session Page Folding + trailing swipe actions), `OnboardingScreen`, `PairingSheet` (QR scanner + gallery decode + paste + 44sp SAS + all 8 failure states + `POST_NOTIFICATIONS` card), `AwayStartSheet`, `AwayControls`.
  - `:feature-request` — `RequestDetailScreen` (single Ask/Confirm/Note + folded Session Pages), pull-to-load `SessionThreadView`, `EndedStateBanner`, `SentReceiptPage`, `SessionInfoSheet`, Smart `SendBar` + `DirectiveMenu`, inline Todos, 4-surface annotations, photo/video/camera/file reply attachments.
  - `:feature-agents` — `AgentsScreen` (monochrome solid/dashed collaboration rails), `AgentDetailScreen` (`WatchCard` + `ReadingTouch` pause + `InterjectBar` with Edit/Withdraw), `NewTaskSheet` (`/skill` autocomplete + `AndroidBiometricGate` + `markPreset`), `TaskProgressScreen`, `SessionMarkEditorSheet`.
  - `:feature-todos` — `TodosScreen`, `TodoProjectScreen` (reorder/swipe/add), `TodoEditSheet`, `TodoDetailView` (collaboration claims/release/threads), global `TodoRefPresenterSheet` (`askhuman://todo/<id>`).
  - `:feature-history` — `HistoryScreen` (former-session-title search + 6 outcome filters), `HistoryDetailScreen` (read-only replay + `HistoryPictures` pruning), `SessionHistorySheet` (8/page pagination).
  - `:feature-macs-settings` — Unified `MacsScreen` (Paired Macs, Background Keepalive & Notifications, Appearance/Theme/Language, General, Quick Replies, Device Identity, Demo/Developer modes, compact Data Usage summary, About/Diagnostics/Forget All — matching iOS `MacsScreen.swift`), `MacDetailScreen` (rename, 12 device icons, Away toggle, Slot Takeover, unpair), `TrafficDetailScreen`, `DeveloperOverlayHost` + `QuickTodoView`.
- **Tier 3 — Application Shell (`com.android.application`)**
  - `:app` — `AskHumanApplication`, `AppContainer` (Live `PhoneEngine` <-> Demo `MockBackend` switching), `MainActivity` (`FragmentActivity`), `AskHumanApp` (5-tab `NavigationBar`/`NavigationRail` shell + global sheets/overlays), `AskHumanConnectionService` (`remoteMessaging` Foreground Service), `AskHumanNotificationManager`, `AppLocaleController`.

## Feature Parity Matrix (iOS -> Android)

| Area | Parity Highlights |
|---|---|
| Security & Wire v1 | X25519 + HKDF-SHA256 + ChaCha20-Poly1305 E2EE, `kid=0`/`kid=1` AAD, binary `0xA1` DEFLATE, `0x01` blob framing, 4-chunk upload ACK windowing, hardware-backed Android Keystore secrets (`allowBackup="false"`). |
| Pairing & Onboarding | 3-step Onboarding + Demo Mode CTA; CameraX + ZXing QR scan (torch, pinch-to-zoom, gallery decode) + manual `ahpair1.` paste; 44sp 6-digit SAS check + countdown; all 8 `PairingFailure` states; reinstall leftover-pairings alert. |
| Inbox & Away Mode | 0.6s-debounced `SyncTitle`, Type/Mac filter, contextual notices (broker refused, 10s trouble, 80%/100% monthly traffic reminder, clock skew, offline Mac), `(project, mac)` grouping with Session Page Folding, swipe Remove/All received, floating teal `AwayStrip` across all 5 root tabs. |
| Request Detail & Annotations | Shared `WebMarkdown` assets (GFM tables Card/Table toggle, Mermaid, code highlight, inline images/file links, `askhuman://todo/` chips), 4-surface annotations (Message text, Markdown/Source attachments, Image Box/Arrow/Pin, Sandboxed HTML Element/Area/Text), pull-to-load 8/page session history, Smart `SendBar` (`Next` -> `Send`) + Quick Replies/Away/Mute directives, Confirm context grid & expiry. |
| Agents & Tasks | Starting/Waiting/Working/Idle/Ended sections, monochrome collaboration rails & badges (zero emojis; orange strictly for human attention), live `WatchCard`, `InterjectBar` (Edit recall + Withdraw), `NewTaskSheet` with `/skill` autocomplete, `BiometricPrompt`, and `SessionMarkEditorSheet` (24 icons, 10 colors, title sync report). |
| Todos & History | iCloud / per-Mac Todos with swipe Complete/Delete/Undo, drag reorder, collaboration claim release, in-app `askhuman://todo/<id>` deep-link sheet; History search across former session titles, 6 outcome filters, pruned picture placeholders. |
| Notifications & Keepalive | Persistent `foregroundServiceType="remoteMessaging"` service keeps MQTT alive at `fg = 1` in background (closing live watches to minimize traffic) and renders local E2E notifications without requiring FCM/APNs; supports EN and Simplified Chinese (`zh-CN`). |

## Quick Start

### Prerequisites

- **JDK 17 or 21** (e.g., Android Studio bundled JBR): set `JAVA_HOME` to your JDK installation.
- **Android SDK** with Platform 35/36 & Build-Tools installed: set `ANDROID_HOME` (or configure `android/local.properties`, which is gitignored).

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"
```

### Build & Run Unit Tests

Always use the repository Gradle 8.13 wrapper inside `android/` (do not invoke a global Gradle 9 installation):

```bash
cd android
./gradlew test testDebugUnitTest assembleDebug --max-workers=4
```

Outputs:
- Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`
- Instrumentation test APK: `android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`

### Install on a Phone or Emulator

```bash
# Install the debug APK onto a connected device or running AVD
adb install -r android/app/build/outputs/apk/debug/app-debug.apk

# Run the on-device Compose E2E instrumentation suite
cd android
./gradlew :app:connectedDebugAndroidTest --max-workers=4
```

### Launch Demo Scenarios via Intent Extras

`MainActivity` accepts optional launch extras for interactive demos, UI testing, and screenshot QA:

```bash
# Full Demo Mode in Dark Theme & Simplified Chinese on Inbox
adb shell am start -W -n com.naituw.humaninloop.android/com.naituw.humaninloop.app.MainActivity \
  --es scenario demo \
  --es tab inbox \
  --es theme dark \
  --es lang zh-CN

# Supported extras:
#   --es scenario    demo|empty|caught_up|offline|quota|markdown|session_page|confirm|
#                    notes_only|agents_collab|away_on|todos_collab|session_history|
#                    marks|syncing|slot_takeover|outdated
#   --es tab         inbox|agents|todos|history|macs
#   --es theme       light|dark|system
#   --es lang        en|zh-CN|system
#   --ez dev_overlay true|false
```

You can also switch between Live Mode and Demo Mode at runtime from **Onboarding -> Try Demo Mode** or **Macs -> Settings -> Demo Mode**.

### Pairing with AskHuman on Mac

1. On your Mac, open **AskHuman Settings -> Remote control -> Multi-Device** and choose **Pair a new phone**.
2. On your Android phone, open AskHuman and tap **Pair a Mac** (or `+` in the Inbox / Macs tab).
3. Scan the QR code (or switch to **Paste code** and paste the `ahpair1.` ticket).
4. Verify the 6-digit check number matches your Mac, then click **Allow** on the Mac.

For end-to-end broker setup (EMQX Cloud, flespi, Cloudflare Workers, or self-hosted Mosquitto) and OEM battery tips, see the [Mobile & Multi-Device setup guide](../docs/wiki/ios-setup.en.md) ([简体中文](../docs/wiki/ios-setup.md)) and [Broker requirements & options](../docs/wiki/ios-broker.en.md).

## Shared Assets & SSOT Generators

Android shares protocol fixtures, WebMarkdown assets, session mark vocabulary/icons, and EN/`zh-CN` string catalogs directly from the monorepo single sources of truth:

```bash
# Verify (or regenerate by omitting --check) Session Mark vocabulary Kotlin constants
node scripts/gen-session-mark-vocab-kotlin.mjs --check

# Verify (or regenerate) the 24 monochrome Session Mark Vector Drawable XMLs
node android/tools/make-mark-icons.mjs --check

# Verify (or regenerate) EN + zh-CN Android strings from iOS .xcstrings catalogs
node android/tools/sync-strings-from-xcstrings.mjs --check
```

`WebMarkdown` and `HtmlAnnotator` web assets (`ios/AskHuman/Resources/{WebMarkdown,HtmlAnnotator}`) are copied automatically into `:core-webview`'s generated build assets at Gradle build time (`:core-webview:copyWebMarkdownAssets`) with zero forked copies committed under `android/`.

## Release Builds, Signing & CI

### Versioning & R8 Shrinking

- `versionName` is automatically read from the monorepo root `package.json` (`version` field) and can be overridden via `ASKHUMAN_ANDROID_VERSION_NAME`.
- `versionCode` is derived monotonically from semver (`major * 10000 + minor * 100 + patch`, falling back to `1` if unreadable) and can be overridden via `ASKHUMAN_ANDROID_VERSION_CODE`.
- The `release` build type enables both `isMinifyEnabled = true` (R8) and `isShrinkResources = true`, with keep rules in `android/app/proguard-rules.pro` for `kotlinx.serialization`, BouncyCastle, HiveMQ MQTT / Netty, and WebView `@JavascriptInterface` bridges.
- Release signing is activated only when all four `ASKHUMAN_ANDROID_*` signing environment variables are set; never commit `.keystore` / `.jks` files or passwords to the repository.

### One-Time Keystore Generation

Create a local PKCS#12 release keystore outside the repository (e.g. under `~/.config/askhuman-android/`):

```bash
mkdir -p "$HOME/.config/askhuman-android"
keytool -genkeypair -v \
  -storetype PKCS12 \
  -keystore "$HOME/.config/askhuman-android/release.keystore" \
  -alias release \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -dname "CN=Sample, OU=Mobile, O=Example, L=Sample, ST=Sample, C=US"
chmod 600 "$HOME/.config/askhuman-android/release.keystore"
```

Keep an encrypted offline backup of this keystore and its passwords — losing the signing key prevents in-place upgrades of previously installed APKs. Because PKCS#12 keystores do not support separate keystore and key passwords, use the same password for both `ASKHUMAN_ANDROID_KEYSTORE_PASSWORD` and `ASKHUMAN_ANDROID_KEY_PASSWORD` (and matching GitHub Secrets).

### Local Release Helper Script

Use `scripts/build-android-release.mjs` to run all three SSOT checks, execute JVM and Robolectric unit tests, assemble the R8-shrunk release APK, verify the signature with `apksigner verify`, and emit `.sha256` checksums:

```bash
# Signed release APK (writes android/build/release/AskHuman-<version>-android.apk + .sha256)
export ASKHUMAN_ANDROID_KEYSTORE_FILE="$HOME/.config/askhuman-android/release.keystore"
export ASKHUMAN_ANDROID_KEYSTORE_PASSWORD="<keystore-password>"
export ASKHUMAN_ANDROID_KEY_ALIAS="release"
export ASKHUMAN_ANDROID_KEY_PASSWORD="<key-password>"
node scripts/build-android-release.mjs

# Signed release APK + Play Store App Bundle (.aab) + install APK onto a connected device
node scripts/build-android-release.mjs --aab --install

# Explicit unsigned R8 release APK (for local size/R8 inspection without signing credentials)
node scripts/build-android-release.mjs --unsigned --skip-tests --out /tmp/askhuman-android-out

# Show all options
node scripts/build-android-release.mjs --help
```

### GitHub Actions CI & Release Workflows

- **PR & Push CI (`.github/workflows/build.yml`, `android` job)**:
  Runs on `ubuntu-24.04` with JDK 21 (Temurin), Node 24, and Gradle caching. Verifies all three Android SSOT generators (`--check`), executes `./gradlew test testDebugUnitTest assembleDebug assembleRelease --max-workers=4` (catching unit test, serialization, and R8 regressions on every PR), and uploads `app-debug.apk` as the `android-debug-apk` workflow artifact.
- **Tag Release (`.github/workflows/release.yml`, `android-release` job)**:
  When the repository secrets below are configured, decodes the keystore to a temporary file, runs `node scripts/build-android-release.mjs`, verifies the signature with `apksigner`, and attaches `AskHuman-<version>-android.apk`, `AskHuman-<version>-android.apk.sha256` (plus an entry in `SHA256SUMS`), and `android-latest.json` (in-app update manifest containing version metadata, release notes, and SHA-256) to the GitHub Release. Desktop macOS signing builds and npm OIDC publishing are gated separately in `preflight`, so forks with `ANDROID_KEYSTORE_*` secrets can publish Android GitHub Releases without upstream Apple/npm credentials. If `ANDROID_KEYSTORE_BASE64` is not configured yet, the job skips cleanly with a notice so desktop and npm releases continue uninterrupted.

### In-App APK Auto-Update

Direct-install APK builds check `https://github.com/susuyan/AskHuman/releases/latest/download/android-latest.json` (GitHub Releases CDN, avoiding unauthenticated REST API rate limits) quietly every 12 hours when online and on demand under **Macs -> About -> App updates**. Before handing a downloaded APK to Android's package installer via `FileProvider` (`REQUEST_INSTALL_PACKAGES`), `ApkSignatureVerifier` enforces three offline checks:
1. Streaming SHA-256 equals the manifest digest (mismatches are deleted immediately).
2. `packageName` matches the installed app and `longVersionCode` is strictly newer.
3. Archive signing certificate SHA-256 fingerprints match the currently installed app's signing certificates (preventing tampered downloads and debug/release key mismatches).

| GitHub Actions Secret | Description |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded release keystore (`base64 -i release.keystore \| tr -d '\n'`) |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Key alias inside the keystore (e.g. `release`) |
| `ANDROID_KEY_PASSWORD` | Private key password |
