# Mobile app setup for iOS and Android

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

## 2. Install the mobile app

In Settings step 2, switch the platform toggle between **iOS** and **Android** to display the matching QR code and download link.

### iOS (TestFlight)

Install [TestFlight](https://apps.apple.com/app/testflight/id899247664) on the iPhone, then open the [join page](https://naituw.github.io/AskHuman/) that the QR code or link in step 2 points to: join the beta, install AskHuman and allow notifications on first launch.

### Android (Android 8.0+ / API 26+)

- **Install from GitHub Releases.** Scan the Android QR code in step 2 or open [GitHub Releases](https://github.com/susuyan/AskHuman/releases/latest) on your phone. Once an Android release is published, download the attached `AskHuman-<version>-android.apk` and optionally verify its `.sha256`. Open the APK and allow installs from that browser if prompted. If no APK is attached, developers can build one locally and install it with ADB.
- **Local USB install (developers)**: build from `android/` and install directly over USB with `adb`:

  ```bash
  cd android && ./gradlew assembleDebug --max-workers=4
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```

  For signed R8 release APKs (`node scripts/build-android-release.mjs`) and full build/test details, see [android/README.md](../../android/README.md).

## 3. Pair the phone

Wait for the Mac to connect to the broker, then choose one method. Each pairing code is **valid for 5 minutes and for one use**. Starting another pairing cancels the current ticket.

- **Scan a QR code from Mac Settings.** In step 3, click **Pair a new phone**. On the phone, open AskHuman and tap **Pair a Mac** → **Scan QR code**. Compare the **6-digit check codes** (SAS). Click **Allow** in Mac Settings only if they match. Otherwise click **Deny**.
- **Paste a code from Terminal.** Run `AskHuman channel ios pair`. On the phone, open **Pair a Mac**, paste the `ahpair1.` code from Terminal and tap **Pair**. Approve in Terminal only if the check codes match. The pairing code contains the broker password. Transfer it only between your own devices. Do not click "Pair a new phone" in Settings during this process.

**After pairing on Android**, allow notifications when prompted. In **Macs → Background & Notifications**, check that **Background keepalive service** is enabled. If the manufacturer limits background activity, set the battery policy for AskHuman to **Unrestricted** and allow auto-start and background activity to keep MQTT connected.

To undo it: click **Revoke** next to the phone in the Mac settings (`AskHuman channel ios revoke <name>`); on the phone use "Unpair this Mac" in the Mac's details, or "Forget all pairings" / "Forget All Macs & Data" at the bottom of the Macs tab. On iOS, reinstalling the app asks whether to keep pairings left in the Keychain; on Android, keys are stored in Android Keystore (`allowBackup="false"`), so uninstalling removes them and you pair again after reinstalling.

## 4. Send a test question

When setup is complete the page shows "Ready". Click **Send test question** and answer it on the phone. This sends an immediate alert without a model call. To test background alerts, put AskHuman in the background on your phone and send the question again.

On **iOS**, other questions are pushed over APNs only after your Mac has been idle for 15 minutes by default; **Push timing** on the page changes it to 5 minutes or "Immediately". On **Android**, notifications arrive immediately over the live `remoteMessaging` foreground MQTT connection whenever **Background keepalive service** is active (no APNs relay or idle-push wait). On both platforms, the phone's inbox never waits: a question shows up as soon as it is asked.

## Several Macs

Use the same broker account on the second Mac. On the first Mac, open "Connection" and click **Copy connection string**. It contains the broker password, so pass it only between your own devices. On the second Mac, pick a broker service in step 1, click "Import from another Mac…", paste the string and click Import. In the **Macs** tab on your phone, tap **Add a Mac** on iOS or **Pair a Mac** on Android and follow step 3. The equivalent commands for the connection string are `AskHuman channel ios export` and `AskHuman channel ios import -`.

## Keeping the Mac visible on the phone

The Mac's background service runs while your Agents work. When the service stops, the phone shows the Mac as offline. To keep the Mac visible, turn on "Keep this Mac reachable" or set "Background service" to "Always running" in Settings → General → Menu bar & background. Turning on "Allow creating Agent tasks from phone or IM" keeps the service running.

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
| **iOS only** · Questions arrive while the app is open, but no APNs alerts | Check notification permission and look for "push is no longer valid" under the phone in Mac Settings. If you use the public relay, `https://askhuman-relay.maipo.me/v1/health` should return `"apns":true` |
| Android stops receiving alerts in the background | Confirm notification permission is granted and **Background keepalive service** is enabled (**Active**) under **Macs → Background & Notifications**. On OEM ROMs (HyperOS/MIUI, ColorOS, OriginOS, MagicOS, OneUI), set AskHuman's battery policy to **Unrestricted** and allow background activity / auto-start |
| **iOS only** · A regular question has not triggered an alert | Alerts wait for the Mac's keyboard and mouse to be idle for the "Push timing" interval (15 minutes by default). Check that "The Mac has been idle for …" keeps growing or set the interval to "Immediately". Open the app to see pending questions |
| **iOS only** · Alerts show only generic text | The notification extension could not decrypt the message. Make sure both devices share the same pairing. After reinstalling the app, pair again or keep the old pairings |
| "This phone's clock differs too much from a Mac's" | Messages allow a clock difference of ±5 minutes. Correct the date and time on both devices |
| That Mac shows offline on the phone | Its background service is not running (it exits when idle without Agent activity). Have an Agent ask once, or turn on "Keep this Mac reachable" on the page |
| You want a Mac gone from the phone | Unpair it in the phone's Mac details and revoke the phone on the Mac |

## Advanced

- **iOS**: building the app yourself (with your own Apple developer account and bundle ID) and running your own push relay: see [Advanced: your own build and push relay](./ios-self-hosting.en.md).
- **Android**: local Gradle builds, 17-module unit & instrumentation tests, and signed R8 Release APK workflow (`scripts/build-android-release.mjs` + GitHub Actions CI): see [android/README.md](../../android/README.md).
