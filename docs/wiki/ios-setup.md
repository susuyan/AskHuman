# iOS App 渠道配置

简体中文 | [English](./ios-setup.en.md)

Agent 在 Mac 上提问，你在 iPhone 或 Android 手机上回答。多台 Mac 可以和同一部手机配对，问题混排在同一个收件箱。配好之后怎么用，见 [手机 App 使用说明](./ios-usage.md)。

**需要准备**：

- 一台装了 AskHuman 的 Mac，和一部 iOS 17 及以上版本的 iPhone，或一部 Android 8.0（API 26）及以上版本的 Android 手机 / 平板；
- 一个自备的 MQTT broker：托管服务的免费额度或自建都可以（EMQX Cloud Serverless、flespi、Cloudflare Workers 或自建 Mosquitto，同一套 Broker 同时支持 iOS、Android 和关联 Mac），见 [Broker 的要求、选择与验证](./ios-broker.md)；
- 不需要 Apple 开发者账号，也不需要 Google Play / FCM：iOS 后台推送默认走公共推送中继，Android 通过前台保活服务直连 MQTT 实时接收端到端加密提醒。

在 AskHuman 设置 → **远程控制** → **多设备互联** 点「开始设置」，页面按三步带你完成：连接 Broker、安装手机端（iOS / Android）、配对手机。也可以点「交给 Agent 配置」，把复制的文字发给你的 Agent。下面是同样的步骤。

## 1. 连接 Broker

1. 按 [Broker 文档](./ios-broker.md)选一条路径（EMQX Cloud Serverless、flespi、Cloudflare Workers 或自建 Mosquitto）配好。配好后你手里要有：
   - **主机**，TLS 端口（默认 `8883`；仅 WSS 的服务如 Cloudflare Workers 填 `0`）和 WSS 端口（默认 `8084`；各服务不同，flespi 和 Cloudflare Workers 是 `443`）；
   - **用户名和密码**：用户名只用字母和数字，它同时是话题命名空间 `ah/<用户名>/`；
   - **访问控制**：这个账号只能读写 `ah/<用户名>/#`。多人共用一个 broker 时必须配，各服务的写法见 Broker 文档。
2. 在第 1 步选 Broker 服务商，填上面这些，点 **测试连接**。它会连上 broker 发一条回环消息（显示走的是 TLS 还是 WSS，以及往返耗时），向推送中继要健康信息（仅用于 iOS APNs，推送中继告警不挡 Android 或关联 Mac），并检查这个账号能不能读写自己话题之外的主题。能的话会给出警告（不挡保存与配对），请到 broker 的访问规则里把账号限制在 `ah/<用户名>/#`。

命令行的等价写法：

```bash
AskHuman channel set ios --enable --host <主机> --username <用户名> \
  --password-stdin                              # 密码从 stdin 读
AskHuman channel test ios
```

「更多设置」里还有推送中继（默认「使用公共中继」，仅用于 iOS APNs 后台推送；Android 与关联 Mac 直接走 MQTT 通信）和本机显示名（手机上显示的 Mac 名字，留空用电脑名），一般不用改。

## 2. 安装 iPhone App

在设置第 2 步中，可切换 **iOS** / **Android** 平台标签查看对应的安装二维码与链接。

### iOS（TestFlight）

在 iPhone 上安装 [TestFlight](https://apps.apple.com/app/testflight/id899247664)，再打开第 2 步的二维码或链接指向的[加入页面](https://naituw.github.io/AskHuman/)：加入测试，安装 AskHuman，首次启动时允许通知。

### Android（Android 8.0+ / API 26+）

- **从 GitHub Releases 下载安装**：用手机扫描第 2 步的 Android 二维码，或打开 [GitHub Releases](https://github.com/Naituw/AskHuman/releases/latest) 下载 `AskHuman-<版本号>-android.apk`（可顺带校验 `.sha256`）并安装。
- **本地 USB 安装（开发者）**：在仓库 `android/` 目录构建后通过 `adb` 安装到真机或模拟器：

  ```bash
  cd android && ./gradlew assembleDebug --max-workers=4
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```

  签名 R8 Release APK（`node scripts/build-android-release.mjs`）以及完整构建与测试说明见 [android/README.md](../../android/README.md)。
- **首次启动与后台保活**：打开 AskHuman，授予通知权限（Android 13+ 的 `POST_NOTIFICATIONS`），并在 **Mac → 后台与通知** 中保持**后台保活服务**开启。Android 通过轻量的 `remoteMessaging` 前台服务直连你的 MQTT Broker，无需 Google Play 服务、FCM 或 iOS APNs 推送中继即可实时接收端到端加密提醒（GMS 与非 GMS / AOSP 机型均可用）。
- **国产 / 厂商系统省电提示**：在 HyperOS / MIUI、ColorOS、OriginOS、MagicOS、OneUI 等对后台管控较严格的 ROM 上，建议在系统应用设置里将 AskHuman 的省电策略设为**无限制**，并允许**自启动 / 后台运行**，避免系统杀掉前台 MQTT 保活服务。

## 3. 配对手机

1. Mac：第 3 步点 **配对新手机**（命令行：`AskHuman channel ios pair`）。出现二维码和配对码，**5 分钟内有效、只能用一次**。
2. 手机：AskHuman 的「Mac」页 → **添加 Mac**（Android 端亦可在引导页点 **配对 Mac**）→ **扫描二维码**（Android 使用本地 CameraX + ZXing 扫码，不依赖 GMS；扫码不方便时选「粘贴配对码」粘贴 `ahpair1.` 文本）。
3. 手机和 Mac 各显示一个 **6 位确认码（SAS）**，核对一致后在 Mac 上点 **允许**。配对完成，手机立刻收到这台 Mac 当前的请求。

要撤销：在 Mac 设置里点这部手机的 **撤销**（`AskHuman channel ios revoke <名称>`）；手机上在 Mac 详情里点「解除与这台 Mac 的配对」，或在「Mac」页底部点「忘记所有配对」/「忘记所有 Mac 与数据」。iOS 重装 App 后会提示是否沿用钥匙串里遗留的配对；Android 的密钥保存在 Android Keystore（`allowBackup="false"`），卸载后会一并清除，重装后重新配对即可。

## 4. 发送测试问题

设置完成后页面显示「已就绪」。点 **发送测试问题**，在手机上回答；这是不调用模型的收答测试，测试问题会立即提醒。想测后台通知，先在手机上关闭 AskHuman 再发一次。

**iOS 端**其它问题默认要等 Mac 空闲 15 分钟才发 APNs 推送，页面里的 **推送时机** 可以改成 5 分钟，或「立即」。**Android 端**在开启**后台保活服务**时通过 `remoteMessaging` 前台 MQTT 长连立即提醒（不经过 APNs 推送中继，也不受空闲等待限制）。两端手机收件箱本身都不受等待限制，问题一出现就能看到。

## 多台 Mac

第二台 Mac 不用重新配 broker。在已配好的那台，展开页面里的「连接设置」点 **复制连接串**（含 broker 密码，只在自己的设备之间传递）；在第二台的第 1 步选一个服务商，点「从另一台 Mac 导入…」，粘贴并点「导入」，再照第 3 步把这部手机配对到它。命令行：`AskHuman channel ios export` 与 `AskHuman channel ios import -`。

## 让手机随时看到这台 Mac

iOS 渠道不会强制后台服务常驻：Agent 在工作时它本来就在线，它停了，手机上这台 Mac 会显示离线。想让手机随时能看到这台 Mac，开启页面里的「保持此 Mac 随时可连接」（等同于设置 → 通用 →「菜单栏与后台」里把「后台服务」设为「常驻」；打开「允许从手机 / IM 创建 Agent 任务」时会固定为常驻）。

## 它怎么工作（以及谁能看到什么）

```
Agent ─► Mac 上的 AskHuman ──MQTT（TLS/WSS）──► 你的 broker ──► iOS / Android 上的 AskHuman
                 └──（仅 iOS）推送中继（云函数）──► APNs ──► iPhone 通知
```

- **端到端加密**：每次配对都会生成一对只有这台 Mac 和这部手机知道的密钥（X25519 + HKDF-SHA256 + ChaCha20-Poly1305）。broker 和推送中继只看得到密文和「谁在线」这类元数据，看不到问题和答案。iOS 锁屏上的问题摘要同样是加密的，由手机上的通知扩展解密，解密失败时只显示一句通用提示。
- **公共推送中继只转发 iOS 推送，不保存任何数据**：它看到登记推送时的设备 token 与 App 的 Bundle ID、推送时的加密信封与句柄，以及请求的网络地址（只在内存里用来限制滥用，不写日志；腾讯云平台自己的访问日志另算）。Apple 的推送密钥只在中继的云函数里，Mac 不保存任何 Apple 密钥。详见[隐私政策](https://naituw.github.io/AskHuman/privacy-zh/)。
- **Android 不依赖推送中继或 Google FCM**：Android 客户端通过 `remoteMessaging` 前台服务直连你的 MQTT broker（TLS 8883 或 WSS 443/8084），在设备本地完成解密并弹出通知；退到后台时会自动关闭实时观察流以降低流量。

## 排查

| 现象 | 处理 |
|---|---|
| 设置页显示「Broker 未连接」 | 点「测试连接」看具体原因。公司网络封了 8883 时会自动改走 WSS 8084；认证失败多半是密码或访问控制不对 |
| App 打开时能收到提问，但没有推送（iOS） | 检查系统通知权限；看 Mac 设置里这部手机下是否有「推送已失效」；打开 `https://askhuman-relay.maipo.me/v1/health`，应该返回 `"apns":true` |
| Android 切到后台后收不到通知 | 确认已授予系统通知权限，并在手机 **Mac → 后台与通知** 中开启**后台保活服务**（状态为「运行中」）。在 HyperOS / MIUI、ColorOS、OriginOS、MagicOS、OneUI 等机型上，将 AskHuman 省电策略设为「无限制」并允许自启动 / 后台运行 |
| 提问发出去很久了，iPhone 一直没有通知 | iOS 通知要等 Mac 键盘和鼠标空闲满「推送时机」（默认 15 分钟）才发，你还在用 Mac 时不推。看页面里的「Mac 已空闲 N 分钟」是否在增长（一直是 0 说明有程序在不停产生输入），或把推送时机改成「立即」。打开 App 总能看到所有待答提问 |
| 推送能到，但只显示通用文案 | iOS 通知扩展没能解密：确认两边是同一次配对；重装 App 后需要重新配对，或选择沿用旧配对 |
| 「手机时间与 Mac 相差过大」 | 消息有 ±15 分钟的重放窗口，校准手机的日期与时间 |
| 手机上这台 Mac 显示离线 | Mac 上的后台服务没在运行（没有 Agent 活动时它会空闲退出）。让 Agent 提问一次，或开启页面里的「保持此 Mac 随时可连接」 |
| 想让手机上不再出现某台 Mac | 在手机的 Mac 详情里解除配对，同时在 Mac 上撤销该手机 |

## 进阶

- **iOS**：自己编译 App（用自己的 Apple 开发者账号和 Bundle ID）并运行自己的推送中继：见 [进阶：自己编译 App 与自建推送中继](./ios-self-hosting.md)。
- **Android**：本地 Gradle 构建、17 模块单元与 UI 测试，以及签名 R8 Release APK 打包流程（`scripts/build-android-release.mjs` 与 GitHub Actions CI）：见 [android/README.md](../../android/README.md)。
