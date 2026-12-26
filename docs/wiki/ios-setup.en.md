# iOS app channel setup

[简体中文](./ios-setup.md) | English

Your Agent asks on the Mac, you answer on your iPhone or Android phone. Several Macs can pair with one phone, and all their questions land in one inbox. For what you can do once it is set up, see [Using the mobile app](./ios-usage.en.md).

**What you need**:

- a Mac with AskHuman installed, and either an iPhone running iOS 17 or later, or an Android phone/tablet running Android 8.0 (API 26) or later;
- an MQTT broker you bring yourself: the free tier of a hosted service or one you run (EMQX Cloud Serverless, flespi, Cloudflare Workers, or self-hosted Mosquitto — the same broker works for iOS, Android, and linked Macs), see [Brokers: requirements, options and verification](./ios-broker.en.md);
- no Apple developer account or Google Play / FCM setup: iOS pushes go through the public push relay by default, while Android delivers real-time end-to-end encrypted alerts directly over MQTT via a foreground keepalive service.

In AskHuman Settings → **Remote control** → **Multi-Device**, click "Start setup". The page walks you through three steps: connect a broker, install the mobile app (iOS or Android) and pair a phone. You can also click "Set up with an Agent" and send the text it copies to your Agent. The steps below are the same.

## 1. Connect a broker

1. Pick one path in the [broker guide](./ios-broker.en.md) (EMQX Cloud Serverless, flespi, Cloudflare Workers or self-hosted Mosquitto) and set it up. When you are done you have:
   - the **host**, a TLS port (default `8883`; `0` for WSS-only brokers such as Cloudflare Workers) and a WSS port (default `8084`; it differs per service, flespi and Cloudflare Workers use `443`);
   - a **username and password**: use letters and digits only for the username; it is also the topic namespace `ah/<username>/`;
   - **access control**: the account may only read and write `ah/<username>/#`. It is required when several people share one broker; the broker guide has the exact steps for each service.
2. In step 1 pick your broker service, fill in the above and click **Test connection**. It connects to the broker and sends itself a message (reporting whether TLS or WSS was used and the round-trip time), asks the push relay for its health (iOS APNs only; a relay warning never blocks Android or linked Macs), and checks whether this account can read or write topics outside its own. If it can, you get a warning (it never blocks saving or pairing); limit the account to `ah/<username>/#` in the broker's access rules.

The same from the command line:

```bash
AskHuman channel set ios --enable --host <host> --username <username> \
  --password-stdin                              # the password is read from stdin
AskHuman channel test ios
```

"More settings" also holds the push relay (default "Use the public relay"; applies to iOS APNs background push only — Android and linked Macs communicate directly over the MQTT broker) and the name this Mac shows on the phone (empty uses the computer name). You rarely need to change either.

## 2. Install the iPhone app

In Settings step 2, switch the platform toggle between **iOS** and **Android** to display the matching QR code and download link.

### iOS (TestFlight)

Install [TestFlight](https://apps.apple.com/app/testflight/id899247664) on the iPhone, then open the [join page](https://naituw.github.io/AskHuman/) that the QR code or link in step 2 points to: join the beta, install AskHuman and allow notifications on first launch.

### Android (Android 8.0+ / API 26+)

- **Download from GitHub Releases**: scan the Android QR code in step 2 or open [GitHub Releases](https://github.com/Naituw/AskHuman/releases/latest) on your phone, download `AskHuman-<version>-android.apk` (and optionally verify its `.sha256`), and install it.
- **Local USB install (developers)**: build from `android/` and install directly over USB with `adb`:

  ```bash
  cd android && ./gradlew assembleDebug --max-workers=4
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```

  For signed R8 release APKs (`node scripts/build-android-release.mjs`) and full build/test details, see [android/README.md](../../android/README.md).
- **First launch & background keepalive**: open AskHuman, allow notifications (`POST_NOTIFICATIONS` on Android 13+), and keep **Background keepalive service** enabled under **Macs → Background & Notifications**. Android maintains an end-to-end encrypted MQTT connection via a lightweight `remoteMessaging` foreground service, delivering real-time alerts without Google Play Services, FCM, or the iOS APNs push relay (works on both GMS and AOSP/non-GMS devices).
- **OEM battery optimization tip**: on ROMs that aggressively stop background apps (such as HyperOS/MIUI, ColorOS, OriginOS, MagicOS, or OneUI), set AskHuman's battery policy to **Unrestricted** (no battery restrictions) and allow background activity / auto-start so the system does not terminate the foreground keepalive service.

## 3. Pair the phone

1. On the Mac: in step 3, click **Pair a new phone** (command line: `AskHuman channel ios pair`). A QR code and a pairing code appear, **valid for 5 minutes and for one use**.
2. On the phone: the **Macs** tab in AskHuman → **Add a Mac** (or **Pair a Mac** on Android) → **Scan QR code** (Android uses on-device CameraX + ZXing, so scanning works on both GMS and non-GMS devices; choose **Paste code** / "Paste the pairing code" when scanning is awkward).
3. The phone and the Mac each show a **6-digit check code** (SAS). Compare them and click **Allow** on the Mac. Pairing is done and the phone immediately receives the Mac's open requests.

To undo it: click **Revoke** next to the phone in the Mac settings (`AskHuman channel ios revoke <name>`); on the phone use "Unpair this Mac" in the Mac's details, or "Forget all pairings" / "Forget All Macs & Data" at the bottom of the Macs tab. On iOS, reinstalling the app asks whether to keep pairings left in the Keychain; on Android, keys are stored in Android Keystore (`allowBackup="false"`), so uninstalling removes them and you pair again after reinstalling.

## 4. Send a test question

When setup is complete the page shows "Ready". Click **Send test question** and answer it on the phone; this tests answering without making a model call, and a test question is notified at once. To test background notification, close AskHuman on the phone and send it again.

On **iOS**, other questions are pushed over APNs only after your Mac has been idle for 15 minutes by default; **Push timing** on the page changes it to 5 minutes or "Immediately". On **Android**, notifications arrive immediately over the live `remoteMessaging` foreground MQTT connection whenever **Background keepalive service** is active (no APNs relay or idle-push wait). On both platforms, the phone's inbox never waits: a question shows up as soon as it is asked.

## Several Macs

A second Mac does not need the broker set up again. On the first one, open "Connection" on the page and click **Copy connection string** (it contains the broker password: pass it only between your own devices); on the second, pick a broker service in step 1, click "Import from another Mac…", paste it and click Import, then pair the phone with it as in step 3. On the command line: `AskHuman channel ios export` and `AskHuman channel ios import -`.

## Keeping the Mac visible on the phone

The iOS channel does not force the background service to stay up: it is running while your Agents work, and when it has stopped the phone shows that Mac as offline. To keep the Mac visible at all times turn on "Keep this Mac reachable" on the page (the same as setting "Background service" to "Always running" in Settings → General → Menu bar & background; turning on "Allow creating Agent tasks from phone or IM" keeps it on).

## How it works, and who can see what

```
Agent ─► AskHuman on the Mac ──MQTT (TLS/WSS)──► your broker ──► iOS / Android AskHuman
                 └── (iOS only) push relay (cloud function) ──► APNs ──► iPhone notification
```

- **End-to-end encrypted.** Every pairing creates a pair of keys (X25519 + HKDF-SHA256 + ChaCha20-Poly1305) only that Mac and that phone know. The broker and the push relay see ciphertext and metadata such as "who is online", never your questions or answers. On iOS, the question summary on the lock screen is encrypted too: the notification extension on the phone decrypts it, and if that fails you only see a generic line.
- **The public push relay only forwards iOS pushes and stores nothing.** It sees the device token and the app's bundle ID when an iPhone registers for pushes, the encrypted envelope and the handle when a push is sent, and the network address of each request (used only in memory to limit abuse, never written to a log; Tencent Cloud's own access logs are separate). The Apple push key lives only in the relay's cloud function; the Mac holds no Apple key. See the [privacy policy](https://naituw.github.io/AskHuman/privacy/).
- **Android needs no push relay or Google FCM.** The Android client maintains a direct, end-to-end encrypted MQTT connection (TLS 8883 or WSS 443/8084) via an Android `remoteMessaging` foreground service and decrypts notifications locally on the device. While in the background it closes live session watches to keep broker traffic low.

## Troubleshooting

| Symptom | What to do |
|---|---|
| Settings say "Broker not connected" | Click "Test connection" for the reason. When the office network blocks 8883 it falls back to WSS 8084 by itself; an authentication failure is usually a wrong password or access control |
| Questions arrive while the app is open, but no pushes (iOS) | Check the system notification permission; look for "push is no longer valid" under the phone in the Mac settings; open `https://askhuman-relay.maipo.me/v1/health`, which should return `"apns":true` |
| Android stops receiving alerts in the background | Confirm notification permission is granted and **Background keepalive service** is enabled (**Active**) under **Macs → Background & Notifications**. On OEM ROMs (HyperOS/MIUI, ColorOS, OriginOS, MagicOS, OneUI), set AskHuman's battery policy to **Unrestricted** and allow background activity / auto-start |
| A question was asked long ago and the iPhone never notified you | On iOS, the notification waits until the Mac's keyboard and mouse have been idle for the "Push timing" setting (15 minutes by default) and is never sent while you are using the Mac. Check that "The Mac has been idle for …" on the page keeps growing (stuck at 0 means some program keeps generating input), or set the push timing to "Immediately". Opening the app always shows every open question |
| Pushes arrive with a generic text only | The iOS notification extension could not decrypt: make sure both sides share the same pairing; after reinstalling the app pair again or keep the old pairings |
| "This phone's clock differs too much from a Mac's" | Messages have a ±15 minute replay window; fix Date & Time on the phone |
| That Mac shows offline on the phone | Its background service is not running (it exits when idle without Agent activity). Have an Agent ask once, or turn on "Keep this Mac reachable" on the page |
| You want a Mac gone from the phone | Unpair it in the phone's Mac details and revoke the phone on the Mac |

## Advanced

- **iOS**: building the app yourself (with your own Apple developer account and bundle ID) and running your own push relay: see [Advanced: your own build and push relay](./ios-self-hosting.en.md).
- **Android**: local Gradle builds, 17-module unit & instrumentation tests, and signed R8 Release APK workflow (`scripts/build-android-release.mjs` + GitHub Actions CI): see [android/README.md](../../android/README.md).
