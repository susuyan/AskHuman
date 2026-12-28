# 手机 App 配置（iOS / Android）

简体中文 | [English](./ios-setup.en.md)

Agent 在电脑上提问，你在 iPhone 或 Android 手机上回答。多台电脑可以和同一部手机配对，所有问题都在同一个收件箱。配好之后怎么用，见 [手机 App 使用说明](./ios-usage.md)。

**需要准备**

- 一台安装了 AskHuman 的 macOS、Windows 或 Linux 电脑，以及一部运行 iOS 17 或更高版本的 iPhone，或一部 Android 8.0（API 26）及以上版本的 Android 手机 / 平板。
- 手机（iOS 或 [Android](./android-setup.md)）与电脑在同一 Wi-Fi 或可互通的私有网络时，可用**直连模式**。需要跨网络连接时，可用 [MQTT Broker](./ios-broker.md)。[关联电脑](./ios-usage.md#关联另一台电脑)需要使用 Broker。
- 两种连接方式默认都使用公共推送中继，不需要 Apple 开发者账号。

在 AskHuman 设置 → **远程控制** → **多设备互联** 点「开始设置」。也可以点「交给 Agent 配置」，把复制的文字发给你的 Agent。在终端或 SSH 会话中运行 `AskHuman channel ios --agent-guide` 可查看适用于当前系统的步骤。`AskHuman channel mobile` 是 `AskHuman channel ios` 的别名。

如果手机不使用 Broker，在设置中选择「直连模式」并点「检查直连状态」。也可以在终端或 SSH 会话中选择直连模式、启用渠道并查看监听端口。

```sh
AskHuman config set channels.ios.mode direct
AskHuman channel enable ios
AskHuman channel test ios
AskHuman channel ios status
```

然后跳到第 2 步。要切回 Broker，可选择一个服务商或运行 `AskHuman config set channels.ios.mode broker`。切换连接方式后需重新配对手机，别名、图标和历史记录都会保留。

## 1. 连接 Broker

1. 按 [Broker 文档](./ios-broker.md)选一条路径（EMQX Cloud Serverless、flespi、Cloudflare Workers 或自建 Mosquitto）配好。配好后你手里要有：
   - **主机**，TLS 端口（默认 `8883`；仅 WSS 的服务如 Cloudflare Workers 填 `0`）和 WSS 端口（默认 `8084`；各服务不同，flespi 和 Cloudflare Workers 是 `443`）；
   - **用户名和密码**：用户名只用字母和数字，它同时是话题命名空间 `ah/<用户名>/`；
   - **访问控制**：这个账号只能读写 `ah/<用户名>/#`。多人共用一个 broker 时必须配，各服务的写法见 Broker 文档。
2. 在第 1 步选 Broker 服务商，填上面这些，点 **测试连接**。它会连上 broker 发一条回环消息（显示走的是 TLS 还是 WSS，以及往返耗时），向推送中继要健康信息（仅用于 iOS APNs，推送中继告警不挡 Android 或关联 Mac），并检查这个账号能不能读写自己话题之外的主题。能的话会给出警告（不挡保存与配对），请到 broker 的访问规则里把账号限制在 `ah/<用户名>/#`。

在命令行中，替换占位符后通过标准输入传入密码，避免把密码写入命令历史或聊天记录。

```bash
AskHuman channel set ios --enable --host <主机> --username <用户名> --password-stdin
AskHuman channel test ios
```

「更多设置」里可以更改推送中继和手机上显示的本机名称。默认使用电脑名，也可以在 `channel set ios` 命令中加上 `--computer-name <名称>` 指定。

## 2. 安装手机 App

在设置第 2 步中，可切换 **iOS** / **Android** 平台标签查看对应的安装二维码与链接。

### iOS（TestFlight）

在 iPhone 上安装 [TestFlight](https://apps.apple.com/app/testflight/id899247664)，再打开第 2 步中的[加入页面](https://naituw.github.io/AskHuman/)，加入测试并安装 AskHuman。首次启动时允许通知。
使用直连模式时，请按提示允许访问本地网络。

### Android（Android 8.0+ / API 26+）

- **从 GitHub Releases 安装**。用手机扫描第 2 步的 Android 二维码，或打开 [GitHub Releases](https://github.com/susuyan/AskHuman/releases/latest)。Android 版本发布后，可从发布附件下载 `AskHuman-<版本号>-android.apk`（可校验 `.sha256`）。打开 APK 安装，如有提示，请允许该浏览器安装应用。若没有 APK 附件，开发者可以在本地构建后通过 ADB 安装。
- **本地 USB 安装（开发者）**：在仓库 `android/` 目录构建后通过 `adb` 安装到真机或模拟器：

  ```bash
  cd android && ./gradlew assembleDebug --max-workers=4
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```

  签名 R8 Release APK（`node scripts/build-android-release.mjs`）以及完整构建与测试说明见 [android/README.md](../../android/README.md)。

## 3. 配对手机

1. 在电脑上点第 3 步的 **配对新手机**，或在自己的交互式终端（包括 SSH）中运行 `AskHuman channel mobile pair`。二维码和配对码**仅 5 分钟内有效、只能用一次**，请妥善保管。
2. 在 iPhone 上打开 AskHuman →「电脑」→ **添加电脑** → **扫描二维码**。也可以粘贴配对码。
3. 核对手机和电脑上的 **6 位确认码**，仅在一致时点电脑上的 **允许** 或在终端输入 `y`。配对后，手机会立刻收到这台电脑当前的请求。

如需撤销，在电脑设置里点这部手机旁的 **撤销**，或运行 `AskHuman channel mobile revoke <名称>`。在手机上可以进入电脑详情，点「解除与这台电脑的配对」，或在「电脑」页底部点「忘记所有配对」。重装 App 后，可以选择沿用 iOS 钥匙串里保存的配对。

## 4. 发送测试问题

页面显示「已就绪」后，点 **发送测试问题** 或运行 `AskHuman channel mobile test-question`，在 120 秒内用手机点「收到」。测试不调用模型，问题会立即推送。想测通知，可以把 App 切到后台再发一次。

其他问题默认在这台电脑空闲 15 分钟后推送。**推送时机**也可以选 5 分钟或「立即」。无法获取空闲时间时（例如无桌面的 Linux 服务器），通知会立即推送。手机在线时，收件箱始终实时更新。

**Android 配对完成后**，按提示允许通知，再到 **Mac → 后台与通知** 检查**后台保活服务**是否开启。若厂商限制后台运行，请将 AskHuman 的省电策略设为**无限制**，并允许自启动和后台运行，保持 MQTT 连接。Android 的密钥保存在 Android Keystore（`allowBackup="false"`），卸载后会一并清除，重装后重新配对即可。

## 配对多台电脑

同一部手机一次只用一个 Broker 账号。在已配好的电脑上，展开「连接设置」并点 **复制连接串**。在第二台电脑的第 1 步选一个服务商，点「从另一台电脑导入…」，粘贴后点「导入」。连接串含有 Broker 密码，请私下传递，用完清空剪贴板。

通过 SSH 操作时，在已配好的电脑上运行下面的命令，将 `HOST` 换成第二台电脑的地址。

```sh
AskHuman channel ios export | ssh HOST 'AskHuman channel ios import -'
```

导入后会切到 Broker 模式。在第二台电脑上运行 `AskHuman channel enable ios`，再按第 3 步配对手机。如需让两台电脑共享提问，见[关联另一台电脑](./ios-usage.md#关联另一台电脑)。

## 保持此电脑随时可连接

后台服务停止后，手机上这台电脑会显示离线。打开「保持此电脑随时可连接」，在没有 Agent 工作时也能保持在线。这等同于在设置 → 通用 → 菜单栏与后台中将「后台服务」设为「常驻」。开启「允许从手机 / IM 创建 Agent 任务」时会固定为常驻。

在 Linux 上，`AskHuman doctor` 可查看服务是否已安装、启用和受托管。使用 `systemd --user` 时，服务可在登录时启动。如需开机启动并在注销后继续运行，可自行运行 `loginctl enable-linger`。没有用户服务管理器时，AskHuman 会在登录图形桌面时自动启动。两者都不可用时，登录后运行 `AskHuman daemon start`，服务可保持常驻，但不会自动启动。

## 它怎么工作（以及谁能看到什么）

```
Agent ─► 电脑上的 AskHuman ─┬─ MQTT（TLS/WSS）─► Broker ─► iPhone
                         ├─ 直连（Wi-Fi 或私有网络）─► iPhone
                         └─ 推送中继 ─► APNs ─► iPhone 通知
```

- **端到端加密**：每次配对都会生成一对只有这台电脑和这部手机知道的密钥。broker 和推送中继只看得到密文和「谁在线」这类元数据，看不到问题和答案。锁屏上的问题摘要同样是加密的，由手机上的通知扩展解密，解密失败时只显示一句通用提示。
- **公共推送中继只转发推送，不保存任何数据**：它看到登记推送时的设备 token 与 App 的 Bundle ID、推送时的加密信封与句柄，以及请求的网络地址（只在内存里用来限制滥用，不写日志；腾讯云平台自己的访问日志另算）。Apple 的推送密钥只在中继的云函数里，电脑不保存任何 Apple 密钥。详见[隐私政策](https://naituw.github.io/AskHuman/privacy-zh/)。
- **本 fork 的 Android 客户端**通过前台保活服务直连 MQTT 实时接收提醒；离线时可用 Server酱 作为补充推送。详见 [android/README.md](../../android/README.md)。

## 排查

| 现象 | 处理 |
|---|---|
| 直连失败 | 检查 iOS 本地网络权限和 `AskHuman channel ios status` 中的监听端口。在电脑的防火墙中允许私有网络访问该端口。如果自动发现失败，可在直连设置中填写手机能访问的主机名或 IP，再扫描新的二维码 |
| 设置页显示「Broker 未连接」 | 点「测试连接」查看原因。TLS 受限时检查服务商的 WSS 端口，认证失败时检查密码和访问规则 |
| **仅 iOS** · App 打开时能收到提问，但没有 APNs 推送 | 检查系统通知权限；看电脑上的 AskHuman 设置里这部手机下是否有「推送已失效」；打开 `https://askhuman-relay.maipo.me/v1/health`，应该返回 `"apns":true` |
| **仅 iOS** · 提问发出很久后仍未收到通知 | 普通提问要等电脑键盘和鼠标空闲满「推送时机」（默认 15 分钟）才推送。看页面中的「本机已空闲…」是否在增长，或把「推送时机」改成「立即」。打开 App 可查看所有待答提问 |
| **仅 iOS** · 推送能到，但只显示通用文案 | 通知扩展没能解密：确认两边是同一次配对；重装 App 后需要重新配对，或选择沿用旧配对 |
| 手机提示时间相差过大 | 消息允许的时钟偏差为 ±5 分钟。请检查手机和电脑上的日期与时间 |
| 手机上这台电脑显示离线 | 确认电脑处于唤醒状态、网络连通且后台服务正在运行。见[保持此电脑随时可连接](#保持此电脑随时可连接) |
| 想从手机上移除某台电脑 | 在手机的电脑详情里解除配对，同时在这台电脑上撤销该手机 |
| Android 切到后台后收不到通知 | 确认已授予系统通知权限，并在手机 **Mac → 后台与通知** 中开启**后台保活服务**。在厂商系统上，将 AskHuman 省电策略设为「无限制」并允许自启动 / 后台运行 |

## 进阶

- **iOS**：自己编译 App（用自己的 Apple 开发者账号和 Bundle ID）并运行自己的推送中继：见 [进阶：自己编译 App 与自建推送中继](./ios-self-hosting.md)。
- **Android**：本地 Gradle 构建、17 模块单元与 UI 测试，以及签名 R8 Release APK 打包流程（`scripts/build-android-release.mjs` 与 GitHub Actions CI）：见 [android/README.md](../../android/README.md)。
