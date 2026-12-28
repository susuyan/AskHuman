# Mobile app setup for iOS and Android

[简体中文](./ios-setup.md) | English

Your Agent asks on the computer, and you answer on your iPhone or Android phone. Pair several computers with the same phone to see all their questions in one inbox. See [Using the mobile app](./ios-usage.en.md) for what you can do after setup.

**What you need**

- AskHuman on a computer running macOS, Windows or Linux, and either an iPhone running iOS 17 or later, or an Android phone or tablet running Android 8.0 (API 26) or later.
- **Direct mode** for iOS and [Android](./android-setup.en.md) on the same Wi-Fi or a reachable private network, or an [MQTT broker](./ios-broker.en.md) for access from other networks. [Linked computers](./ios-usage.en.md#link-another-computer) require a broker.
- The public push relay works by default with either connection method. You don’t need an Apple developer account.

Open Settings → **Remote control** → **Multi-Device** and click **Start setup**. You can also click **Set up with an Agent** and send the copied instructions to your Agent. In a terminal or over SSH, `AskHuman channel ios --agent-guide` shows the steps for your system. `AskHuman channel mobile` is an alias for `AskHuman channel ios`.

For iOS or Android without a broker, select **Direct mode** in Settings and click **Check readiness**. From a terminal or over SSH, you can select Direct mode, enable the channel and check the listening port.

```sh
AskHuman config set channels.ios.mode direct
AskHuman channel enable ios
AskHuman channel test ios
AskHuman channel ios status
```

Then skip to step 2. To switch back, select a broker or run `AskHuman config set channels.ios.mode broker`. Pair your phones again after switching connection methods. Aliases, icons and history are preserved.

## 1. Connect a broker

1. Pick one path in the [broker guide](./ios-broker.en.md) (EMQX Cloud Serverless, flespi, Cloudflare Workers or self-hosted Mosquitto) and set it up. When you are done you have:
   - the **host**, a TLS port (default `8883`; `0` for WSS-only brokers such as Cloudflare Workers) and a WSS port (default `8084`; it differs per service, flespi and Cloudflare Workers use `443`);
   - a **username and password**: use letters and digits only for the username; it is also the topic namespace `ah/<username>/`;
   - **access control**: the account may only read and write `ah/<username>/#`. It is required when several people share one broker; the broker guide has the exact steps for each service.
2. In step 1 pick your broker service, fill in the above and click **Test connection**. It connects to the broker and sends itself a message (reporting whether TLS or WSS was used and the round-trip time), asks the push relay for its health (iOS APNs only; a relay warning never blocks Android or linked Macs), and checks whether this account can read or write topics outside its own. If it can, you get a warning (it never blocks saving or pairing); limit the account to `ah/<username>/#` in the broker's access rules.

From the command line, replace the placeholders and pass the password through standard input. Keep it out of shell history and chat.

```bash
AskHuman channel set ios --enable --host <host> --username <username> --password-stdin
AskHuman channel test ios
```

Under **More settings**, you can change the push relay and the name shown on the phone. The default is the computer’s name. To choose a different name on the command line, add `--computer-name <name>` to `channel set ios`.

## 2. Install the mobile app

In Settings step 2, switch the platform toggle between **iOS** and **Android** to display the matching QR code and download link.

### iOS (TestFlight)

Install [TestFlight](https://apps.apple.com/app/testflight/id899247664) on the iPhone, then open the [join page](https://naituw.github.io/AskHuman/) linked in step 2. Join the beta, install AskHuman and allow notifications on first launch.
If you chose Direct mode, allow local network access when prompted.

### Android (Android 8.0+ / API 26+)

- **Install from GitHub Releases.** Scan the Android QR code in step 2 or open [GitHub Releases](https://github.com/susuyan/AskHuman/releases/latest) on your phone. Once an Android release is published, download the attached `AskHuman-<version>-android.apk` and optionally verify its `.sha256`. Open the APK and allow installs from that browser if prompted. If no APK is attached, developers can build one locally and install it with ADB.
- **Local USB install (developers)**: build from `android/` and install directly over USB with `adb`:

  ```bash
  cd android && ./gradlew assembleDebug --max-workers=4
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```

  For signed R8 release APKs (`node scripts/build-android-release.mjs`) and full build/test details, see [android/README.md](../../android/README.md).

## 3. Pair the phone

1. Click **Pair a new phone** in step 3 or run `AskHuman channel mobile pair` in your own interactive terminal, including over SSH. Keep the QR code and pairing code private. They are **valid for 5 minutes and one use**.
2. On the iPhone, open **Computers** → **Add a computer** → **Scan QR code**. You can also paste the pairing code.
3. Compare the **6-digit check codes** shown on the phone and computer. Only if they match, click **Allow** or answer `y` in the terminal. The phone receives all open requests from this computer.

To revoke access, click **Revoke** next to the phone in Settings or run `AskHuman channel mobile revoke <name>`. On the phone, choose **Unpair this computer** in the computer’s details or **Forget all pairings** at the bottom of the Computers tab. After reinstalling the app, you can keep the pairings saved in the iOS Keychain.

## 4. Send a test question

When the page shows **Ready**, click **Send test question** or run `AskHuman channel mobile test-question`. Tap **Received** on the phone within 120 seconds. This test sends a push immediately without calling a model. To test notifications, put the app in the background and send another test.

For other questions, the default is to send a notification after 15 minutes of inactivity on this computer. Under **Push timing**, choose 5 minutes or **Immediately** to hear sooner. If idle time is unavailable, as on a headless Linux server, notifications go out immediately. A connected phone’s inbox always updates right away.

**After pairing on Android**, allow notifications when prompted. In **Macs → Background & Notifications**, check that **Background keepalive service** is enabled. If the manufacturer limits background activity, set the battery policy for AskHuman to **Unrestricted** and allow auto-start and background activity to keep MQTT connected. On Android, keys are stored in Android Keystore (`allowBackup="false"`), so uninstalling removes them and you pair again after reinstalling.

## Pair several computers

A phone uses one broker account at a time. On the configured computer, open **Connection** → **Copy connection string**. On the second computer, choose a broker in step 1, click **Import from another computer…**, paste the string and click **Import**. The string contains the broker password. Transfer it privately and clear the clipboard afterward.

Over SSH, run this on the configured computer, replacing `HOST` with the second computer.

```sh
AskHuman channel ios export | ssh HOST 'AskHuman channel ios import -'
```

Import selects Broker mode. Run `AskHuman channel enable ios` on the second computer, then pair the phone with it as in step 3. To share requests between computers, see [Link another computer](./ios-usage.en.md#link-another-computer).

## Keep this computer reachable

The phone shows a computer as offline when its background service stops. Turn on **Keep this computer reachable** to run the service between Agent sessions. This is the same as choosing **Always running** under Settings → General → Menu bar & background → Background service. **Allow creating Agent tasks from phone or IM** keeps it on.

On Linux, `AskHuman doctor` reports whether the service is installed, enabled and supervised. With `systemd --user`, it can start at login. To start at boot and keep it running after logout, you can enable lingering yourself with `loginctl enable-linger`. Without a user service manager, AskHuman uses graphical login autostart where available. If neither is available, run `AskHuman daemon start` after logging in. The service can stay running, but won’t start automatically.

## How it works, and who can see what

```
Agent ─► AskHuman on the computer ─┬─ MQTT (TLS/WSS) ─► broker ─► iPhone
                                  ├─ Direct (Wi-Fi or private network) ─► iPhone
                                  └─ push relay ─► APNs ─► iPhone notification
```

- **End-to-end encrypted.** Every pairing creates a pair of keys only that computer and that phone know. The broker and the push relay see ciphertext and metadata such as "who is online", never your questions or answers. The question summary on the lock screen is encrypted too: the notification extension on the phone decrypts it, and if that fails you only see a generic line.
- **The public push relay only forwards pushes and stores nothing.** It sees the device token and the app's bundle ID when the phone registers for pushes, the encrypted envelope and the handle when a push is sent, and the network address of each request (used only in memory to limit abuse, never written to a log; Tencent Cloud's own access logs are separate). The Apple push key lives only in the relay's cloud function; the computer holds no Apple key. See the [privacy policy](https://naituw.github.io/AskHuman/privacy/).
- **This fork’s Android client** keeps a foreground MQTT connection for live alerts, and can use ServerChan as an optional offline fallback. See [android/README.md](../../android/README.md).

## Troubleshooting

| Symptom | What to do |
|---|---|
| Direct mode cannot connect | Check local network permission on iOS and the port shown by `AskHuman channel ios status`. Allow that port through the computer’s firewall on your private network. If discovery fails, enter a reachable hostname or IP in Direct mode settings and scan a fresh QR code |
| Settings say "Broker not connected" | Click **Test connection**. If TLS is blocked, check the WSS port for your broker. For an authentication failure, check the password and access rules |
| **iOS only** · Questions arrive while the app is open, but no APNs pushes | Check the system notification permission; look for "push is no longer valid" under the phone in AskHuman Settings on the computer; open `https://askhuman-relay.maipo.me/v1/health`, which should return `"apns":true` |
| **iOS only** · A notification is late | Regular questions wait until the computer’s keyboard and mouse have been idle for the **Push timing** interval (15 minutes by default). Check whether “This computer has been idle for …” is increasing, or set **Push timing** to **Immediately**. Open the app to see all pending questions |
| **iOS only** · Pushes arrive with a generic text only | The notification extension could not decrypt: make sure both sides share the same pairing; after reinstalling the app pair again or keep the old pairings |
| The phone reports a clock mismatch | Messages allow a clock difference of ±5 minutes. Check the date and time on the phone and computer |
| The computer appears offline | Check that it is awake, connected and running the background service. See [Keep this computer reachable](#keep-this-computer-reachable) |
| You want to remove a computer | Unpair it on the phone and revoke the phone on that computer |
| Android stops receiving alerts in the background | Confirm notification permission is granted and **Background keepalive service** is enabled under **Macs → Background & Notifications**. On OEM ROMs, set AskHuman’s battery policy to **Unrestricted** and allow background activity / auto-start |

## Advanced

- **iOS**: building the app yourself (with your own Apple developer account and bundle ID) and running your own push relay: see [Advanced: your own build and push relay](./ios-self-hosting.en.md).
- **Android**: local Gradle builds, 17-module unit & instrumentation tests, and signed R8 Release APK workflow (`scripts/build-android-release.mjs` + GitHub Actions CI): see [android/README.md](../../android/README.md).
