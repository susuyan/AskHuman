# 主机与按 Agent 一键静音（Host & Per-Agent One-Click Mute）

- 状态：**Phase 1 & Phase 2 已全部实现并通过跨平台验证**（2026-12-27；分支 `feat/agent-mute`，独立 Dev Worktree `../AskHuman-agent-mute`）
- 分支：`feat/agent-mute`（独立 Dev Worktree `../AskHuman-agent-mute`）
- 范围：在不卸载或改动任何宿主配置的前提下，为单台主机与单个已集成 Agent（Codex、Antigravity、Claude Code、Cursor、Grok、Pi、DeepSeek Harness）提供「无待处理人工请求即可一键 Mute」的轻量运行时接管开关，并实现桌面端（托盘 / 设置 / 控制台 / CLI）与移动端（iOS / Android）及 Mac 互联的双向实时同步
- 前置阅读：[`../architecture-invariants.md`](../architecture-invariants.md)「Away / mute safety」、[`session-marks.md`](session-marks.md)（归属 Mac 单一写入者模式）

---

## 1. 要解决的问题

用户在某台主机上配置好多个 Agent 的 AskHuman 集成（MCP、规则、Hooks、权限审批、结束确认、多 Profile）后，目前「已集成」等价于「始终强制接管」。想临时回到官方客户端直聊，或只在部分 Agent 上使用 AskHuman 时，面临四个痛点：

1. **没有轻量一键开关**：单台 Mac 的托盘、设置页、CLI、手机 App 均无法一键静音整台主机或某个特定 Agent（现有 `GlobalMode::Mute` 仅在多 Mac 互联的控制台筛选菜单中露出，且不支持按 Agent 粒度）。
2. **静音不彻底仍有干扰**：现有单会话 `mute` 不跳过 `PermissionRequest` 权限审批 Hook、`SessionStart` 协议注入和 `failure_confirmation` 出错确认卡，静音后仍会被频繁弹窗打断。
3. **配置与接管耦合**：若改切 `agents mode <agent> none` 卸载，则会删写 `~/.codex`、`~/.gemini` 等宿主文件，恢复麻烦且已启动会话常需重启。
4. **手机与桌面状态割裂**：手机端看不到某台 Mac 已接管了哪些 Agent，也无法远程一键静音或恢复；`away.state` / `away.set` 的 `muteAll` 在 iOS/Android 协议层尚未接入。

---

## 2. 核心设计决策

| # | 主题 | 结论 |
|---|---|---|
| D1 | **配置与接管解耦** | Mute 是纯运行时状态，**绝不删写或修改** `~/.codex`、`~/.gemini`、`~/.claude`、`~/.cursor`、`~/.grok`、`~/.pi`、`~/.dsh` 等任何宿主文件；所有集成模式、权限记忆、协作风格、Profile 原封不动，秒级切换。 |
| D2 | **Zero-Pending Gate（核心简化不变量）** | 仅当目标范围（单个 Agent 或整台主机）**当前没有等待人工介入的阻塞请求**（`blocking_pending == 0`）时，才允许开启 Mute；若 `> 0`，Daemon 拒绝开启并返回待处理条数与首个请求 ID，引导用户先处理完再一键 Mute。**解除 Mute 永远无条件放行。** |
| D3 | **什么算阻塞请求** | `RequestRegistry` 中正在等人类处理的请求：`ask`（`!r#async && !is_note && supervised_by.is_none() && probe.is_none()`）、`confirm`（权限审批）、`held`（出错确认卡）。**异步 Note（`--no-reply`）与子 Agent 监督请求不阻塞 Mute。** |
| D4 | **跨 Agent 互不阻塞** | 某台主机上若 Codex 有 1 条待审批请求，仅阻塞「静音 Codex」与「静音整台主机」；同主机上没有待处理请求的 Antigravity / Claude 依然可以直接一键静音。 |
| D5 | **三层模型与优先级** | `global.mute_all`（整机一键总闸）> `muted_agents[kind]`（按 Agent 静音）> `sessions[sid]`（单会话 `Mute` / `Away` / `Normal`）> `global.away`（整机离开模式）> `Normal`。 |
| D6 | **正交记忆** | `muted_agents` 独立持久化于 `global` 之外：开启再关闭「整机静音」或「离开模式」时，此前单独静音的 Agent 集合保持原样不丢失。 |
| D7 | **单一事实来源（SSOT）** | 归属 Mac 的 `AwayEngine` 与 `~/.askhuman/state/away.json` 是唯一写入者（原子写入，向后兼容旧文件）。其他 Mac 与手机只持有同步副本，任何切换一律发指令给归属 Mac 执行并等待其回推最新 `away.state`。 |
| D8 | **全拦截点零干扰放行** | 短生命周期 Hook 继续零 IPC 直读 `away.json`（缺失或损坏时 fail-open），将 `away::session_muted(sid)` 升级为统一判定 **`away::is_muted(kind, sid)`**，覆盖 `SessionStart`、`PermissionRequest`、`Stop`、`AskUserQuestion`、`failure_confirmation` 与 MCP/CLI `ask` / `--whats-next`。 |
| D9 | **Antigravity 静态规则策略** | 不删改 `~/.gemini/config/plugins/askhuman/rules/AGENTS.md`。静音期间，若 Antigravity 会话主动调用 `askhuman_mcp`，服务端立即返回停用回执（不弹窗、不推送、不阻塞），模型依据规则首条直接退回官方界面正常回复。 |
| D10 | **只读生命周期保留** | `__agent-hook` 生命周期追踪在 Mute 期间照常上报（与 `ASKHUMAN_SILENT=1` 一致）：控制台与手机仍可见各 Agent 运行态，但不触发任何弹窗、推送或拦截。 |
| D11 | **原子并发封堵** | 在 Daemon 入口对 `TaskRequest` 与 `ConfirmTask` 入队前均复查内存态 `state.away`：要么请求先入 `RequestRegistry` 拦住随后的 Mute，要么 Mute 先落盘并让并发到达的请求直接走放行/自动回复，绝不产生「已 Mute 却挂着待答请求」的撕裂状态。 |
| D12 | **安全红线** | 与 `AskHuman away off` 一致，CLI `AskHuman mute` 的所有写操作（`on` / `off` / `<agent> on|off`）在检测到调用方处于 Agent 进程树内（`invoked_by_agent()`）时一律拒绝；只读 `AskHuman mute status` 允许直读 `away.json`（不启 Daemon、不碰 Keychain）。 |
| D13 | **Unmute 静默恢复** | 解除整机或 Agent 级 Mute 时，新会话自动恢复完整接管；**绝不主动唤醒任何空闲会话**（避免产生计费 turn）。仅对仍活跃且支持 `HookQueue` 的会话按需投递非唤醒的 `SystemNotice`（`code: "unmute"`）。 |
| D14 | **协议兼容** | 本地 IPC 保持 **`PROTOCOL_VERSION = 7`**（仅扩展 `AwayOp` 变体与 `AwaySnapshot` 可选字段，不增减 `ClientMsg` / `ServerMsg` 变体）；`wire-v1` 通过可选字段 + `Caps.agentMute` 能力位向后兼容旧版手机与旧版 Mac。 |
| D15 | **双期落地** | Phase 1 完成 Rust 引擎 + 全拦截点放行 + CLI + 桌面端（托盘 / 设置 / 控制台）闭环并实测；Phase 2 完成 `wire-v1` + Mac 互联 + iOS & Android 双向实时同步。 |

---

## 3. 数据模型与持久化

### 3.1 `~/.askhuman/state/away.json`

沿用 `STATE_VERSION = 1`，仅增加向后兼容的可选字段 `mutedAgents`（空时省略序列化，旧版 JSON 反序列化默认为空表）：

```json
{
  "version": 1,
  "global": {
    "muteAll": false,
    "sinceMs": 1792900000000,
    "note": "开会中，可自行决策",
    "replies": 2
  },
  "mutedAgents": {
    "codex": { "sinceMs": 1792900100000, "replies": 1 },
    "antigravity": { "sinceMs": 1792900200000, "replies": 0 }
  },
  "sessions": {
    "sid:019a...": { "mode": "mute", "sinceMs": 1792900300000, "replies": 0, "lastSeenMs": 1792900300000 }
  }
}
```

- `AgentMuteEntry`：`{ since_ms: u64, replies: u32 }`（键为 `AgentKind::as_str()`：`cursor` / `claude` / `codex` / `grok` / `pi` / `antigravity` / `dsh`）。
- `AwayState::is_idle()` 更新为 `self.global.is_none() && self.muted_agents.is_empty() && self.sessions.is_empty()`；空闲时仍删除 `away.json` 保持状态目录整洁。
- 保留 `AwayState::effective(key)` 兼容旧调用，新增 `AwayState::effective_for(kind: Option<AgentKind>, key: Option<&str>) -> Effective`：
  1. `global.mute_all == true` → `Effective::Mute { scope: MuteScope::Global, since_ms }`
  2. `kind` 命中 `muted_agents` → `Effective::Mute { scope: MuteScope::Agent(kind), since_ms }`
  3. `key` 命中 `sessions` → `Mute` / `Away` / `Normal`
  4. `global.is_some()` → `Effective::Away { scope: Global, ... }`
  5. 否则 → `Effective::Normal`
- `AwayState::any_away()` 语义不变（仅在离开模式生效时为 `true`，不含 Mute）；新增 `AwayState::is_global_muted()` 与 `AwayState::is_agent_muted(kind)`。

### 3.2 Hook 侧只读辅助函数

将 `daemon::away::session_muted(session_id: &str)` 升级（并保留旧函数委托给新函数以便平滑迁移）：

```rust
pub fn is_muted(kind: Option<AgentKind>, session_id: Option<&str>) -> bool
pub fn is_muted_at(path: &Path, kind: Option<AgentKind>, session_id: Option<&str>) -> bool
```

- 仅读取 `~/.askhuman/state/away.json`，不触碰 Daemon Socket，不触碰 Keychain，文件不存在或无法解析时一律返回 `false`（fail-open）。
- 注意：哪怕 `session_id` 为空或尚未分配（例如早期 `SessionStart` 阶段），只要 `global.mute_all == true` 或 `kind` 在 `muted_agents` 中，`is_muted` 仍准确返回 `true`。

---

## 4. Zero-Pending Gate（零待处理闸门）

### 4.1 判定范围与归属

在 `RequestRegistry` 新增聚合查询方法：

```rust
pub struct MuteBlocked {
    pub count: usize,
    /// Agents that currently own blocking pending requests (deduplicated, stable order).
    pub agents: Vec<String>,
    /// First blocking request id for one-click focus / jump.
    pub first_request_id: Option<String>,
}

pub enum MuteTarget {
    Host,
    Agent(AgentKind),
}
```

遍历 `RequestRegistry` 中的活动项，仅计入满足以下条件的条目：

1. **Ask 条目**：`!entry.is_note && !entry.request().r#async && entry.supervised_by.lock().is_none() && entry.probe.is_none()`（含 `held` 出错确认卡）；
   - 按 `MuteTarget::Host`：全部计入；
   - 按 `MuteTarget::Agent(target)`：仅当 `entry.agent_family() == Some(target)` 时计入。
2. **Confirm 条目（权限审批）**：全部属于阻塞人类审批；
   - 按 `MuteTarget::Host`：全部计入；
   - 按 `MuteTarget::Agent(target)`：仅当 `AgentKind::parse(&confirm.agent_kind) == Some(target)` 时计入。

### 4.2 仲裁与并发边界

- **执行 Mute 时**（`AwayOp::SetGlobal { mode: GlobalMode::Mute, .. }` 或 `AwayOp::SetAgentMute { agent, muted: true }`）：
  1. 在 Daemon 状态更新入口（`away_ops::apply_away_op_checked`）调用 `state.registry.blocking_pending_for(target)`；
  2. 若 `blocked.count > 0`，**不修改 `AwayState`、不写盘、不广播**，直接向调用方返回 `blocked` 信息；
  3. 若 `blocked.count == 0`，写入 `AwayState` 并广播。
- **执行 Unmute / Away / 单会话设置时**：不经过该闸门，立即生效。
- **微秒级竞态封堵**：
  - `TaskRequest` 进入 `handle_submit` 时本就先经过 `state.away.judge_task(&task, now_ms())`（升级为携带 `agent_kind`），命中 Mute 直接 `finish_auto_reply`，不进入 `RequestRegistry`；
  - `ConfirmTask` 进入 `handle_submit_confirm` 时，在 `RequestRegistry::insert_confirm` 之前新增 `state.away.is_muted(AgentKind::parse(&task.agent_kind), Some(&task.agent_session_id))` 检查，命中则立即回复 `ServerMsg::ConfirmFallback { reason: ConfirmFallbackReason::NoAvailableChannel }`（保持 IPC v7 兼容），`__permission-hook` 收到后静默返回 `None`，把审批交回官方客户端。

---

## 5. 全拦截点行为矩阵

| 拦截点 | 代码位置 | 检查方式 | Mute 命中时行为 |
|---|---|---|---|
| **Codex `SessionStart` 协议注入** | `src-tauri/src/agents/context_recovery.rs` | `away::is_muted(Some(kind), Some(&session_id))` | 跳过协议注入，输出空（与 `ASKHUMAN_SILENT` / `delegated` 一致，记 guard audit `reason: "muted"`） |
| **`PermissionRequest` 权限审批**（Codex / Claude / DSH） | `src-tauri/src/permissions.rs` + `daemon/runtime/mod.rs` | Hook 侧 `away::is_muted(Some(host_kind), (!perm_sid.is_empty()).then_some(perm_sid.as_str()))` + Daemon 侧复核 | 返回 `None`（fail-open），官方客户端弹出原生权限审批 |
| **`Stop` 结束确认**（全 7 个 Agent） | `src-tauri/src/agents/stop.rs` | `away::is_muted(Some(kind), Some(session_id))` | 跳过结束确认，记 `reason: "muted"` |
| **`AskUserQuestion`**（Claude / DSH） | `src-tauri/src/ask_question.rs` | `away::is_muted(Some(host.kind()), session_id.as_deref())` | 返回 `None`，交回官方原生提问选择器 |
| **出错确认卡** | `src-tauri/src/daemon/runtime/failure_confirmation.rs` | `enabled(kind, &sid)` 增加 `!state.away.is_muted(Some(kind), Some(&sid))` | 跳过建卡与推送 |
| **MCP / CLI `ask`、`--whats-next`** | `src-tauri/src/daemon/away.rs` `judge_task` | `AskFacts` 携带 `agent_kind: Option<AgentKind>` | 返回 `AutoKind::Mute` 停用指引（不弹窗、不推送；Antigravity 静态规则会话调一次即退回官方直聊） |
| **MCP `set_session_title` / CLI `agents title`** | `src-tauri/src/agents/title.rs` | 只读辅助，不打扰用户 | 维持静默无感运行（不拦截、不报错） |
| **生命周期上报 `__agent-hook`** | `src-tauri/src/agents/report.rs` | 不过滤 | 照常上报，控制台和手机可观测会话状态 |

> **单会话 Mute 一致性**：升级为统一调用 `away::is_muted(kind, sid)` 后，单会话 Mute 同样会跳过该会话的 `PermissionRequest` 与 `failure_confirmation`，同步更新弹窗/手机端对应提示文案（不再写「权限审批与出错通知除外」）。

---

## 6. 协议与跨端同步契约

### 6.1 本地 IPC（保持 `PROTOCOL_VERSION = 7`）

- `AwayOp` 新增变体（`#[serde(tag = "op", rename_all = "camelCase")]`）：
  ```rust
  AgentMute {
      agent: String,
      muted: bool,
  }
  EndMute {
      #[serde(default)]
      all_agents: bool,
  }
  ```
  - `EndMute` 仅在 `global.mute_all == true` 时清除整机静音（并按 `all_agents` 可选清空 `muted_agents`），绝不误删离开模式；相应地 `AwayOp::End` 仅清除离开模式，绝不误解整机静音。
  - `MuteBlocked` 含可选字段 `reason`（如 Daemon 恢复期返回 `reason: "restoring"`）。
- `AwaySnapshot` 新增可选字段（`#[serde(default, skip_serializing_if = ...)]`）：
  - `muted_agents: Vec<MutedAgentSnapshot>`（`{ agent, since_ms, replies }`）
  - `configured_agents: Vec<String>`（本机 `agent_mode::current != Mode::None` 的已集成 Agent 列表；Dev Instance 遵循隔离规则不扫描用户真实配置）
  - `blocked: Option<MuteBlocked>`（仅在当次 `ClientMsg::Away` 被 Zero-Pending Gate 拒绝时附带返回；正常广播快照中恒为 `None`）
- `AwayResult`（`src-tauri/src/ipc/multiplex.rs`，跨 Mac `TargetAway`）：新增 `Blocked(MuteBlocked)` 变体，让跨 Mac 操控与本机共用同一套拒绝提示与跳转体验。
- `ClientMsg` 与 `ServerMsg` 顶层枚举零变动，`protocol_v7_wire_contract_is_frozen` 保持绿色。

### 6.2 `wire-v1`（Mac ↔ iOS / Android / Mac Multiplex）

先更新跨语言夹具 `ios/Fixtures/wire-v1/messages.json`（及 Android 协议测试），再同步 Rust / Swift / Kotlin 三端：

1. **能力位 `Caps`**（`src-tauri/src/ios/wire.rs`、`AHProtocol`、`android/core-protocol`）：
   - 新增可选布尔字段 `agentMute: bool`（`false` 时省略）。旧端未声明时不显示按 Agent 静音列表并给出温和提示。
2. **`away.state`（Mac → 手机 / 其他 Mac）**：
   - 补齐 `muteAll: Bool?` 在 Swift (`AHProtocol/Messages.swift`) 与 Kotlin (`MessagesAgentsTasks.kt`) 中的编解码；
   - 新增可选字段：
     - `mutedAgents: [String]?`（如 `["codex", "antigravity"]`，空时省略）
     - `configuredAgents: [String]?`（本机已集成的 Agent 列表，如 `["codex", "antigravity", "grok", "dsh"]`，供手机动态渲染开关）
   - 变更检测：`ios/gateway/mod.rs` 的 `tick_away` 同步跟踪 `last_muted_agents` 与 `last_configured_agents`，任一变化立即推送新 `rev` 的 `away.state`；当桌面执行 `agents mode` 增删集成时主动触发刷新。
3. **`away.set`（手机 / 其他 Mac → Mac）**：
   - Swift / Kotlin 补齐 `muteAll: Bool?` 与 `allAgents: Bool?` 字段（`on: false, muteAll: true` 开启整机静音；`on: false, muteAll: false, allAgents?: true` 解除整机静音且不误删离开模式；保留 `on: true, muteAll: false` 兼容 Phase 1 Mac 显式切换 Away）；
4. **新增 `away.agent.set` 与 `away.mute.ack`（手机 / 其他 Mac ↔ Mac）**：
   ```json
   { "type": "away.agent.set", "body": { "clientMsgId": "am1", "agent": "codex", "muted": true } }
   { "type": "away.mute.ack", "body": { "clientMsgId": "am1", "ok": false, "reason": "blockedByPending", "count": 2, "agents": ["codex"], "firstRequestId": "req-1" } }
   ```
   - 与 `away.set` / `away.session.set` 共用网关幂等日志（`clientMsgId` + body hash）；
   - 成功时 Mac 落盘并广播新 `rev` 的 `away.state` 并回 `away.mute.ack(ok: true)`；被阻塞时回结构化 `away.mute.ack(ok: false, reason: "blockedByPending" | "restoring" | "invalidAgent", count?, agents?, firstRequestId?)`。

---

## 7. 各端交互设计

### 7.1 桌面菜单栏托盘（`src-tauri/src/app/gui_host.rs`）

- 在托盘一级菜单（与「离开模式」并列或整合为「接管控制」区），**单台 Mac 也始终显示**「静音接管」子菜单（当全局静音或存在已静音 Agent 时，菜单标题直观带状态标记，例如 `静音接管（已静音全部）` / `静音接管（已静音 2 个）`）：
  - 第 1 项：**`✓ 静音本机全部 Agent`**（或当本机有待处理请求且未静音时显示：`静音本机全部 Agent（先处理 N 条请求）`，点击直接打开/聚焦对应弹窗）；
  - 分割线；
  - 本机已集成 Agent 列表（仅列 `configured_agents`，顺序固定）：
    - 无阻塞请求：点击直接一键勾选/取消静音（如 `✓ Codex`、`Antigravity`）；
    - 有阻塞请求且未静音：显示 `Codex（先处理 1 条请求）`，点击直接聚焦该 Agent 的待处理弹窗；
  - 全局静音激活时，托盘图标叠加静音徽标（与离开模式的月亮徽标视觉区分）。
- 多 Mac 配对时，现有「Mac 设备」子菜单下每台在线远端 Mac 也补齐「静音这台 Mac 全部 Agent / 恢复接管」。

### 7.2 桌面设置 → Agents（`AgentsHubPage.vue` & `AgentPage.vue`）

- **`AgentsHubPage.vue`**：
  - 顶部在「行为设置」之上或「Agents」分组头增加一行 **「静音本机全部 Agent」** 开关（带副文案说明：保留全部集成配置，仅暂停接管）；
  - 每个 **已集成（`mode != none`）** 的 Agent 行右侧新增紧凑的 **接管 / 已静音 Switch**（点击阻止冒泡不跳详情页）：
    - 开启（接管中）→ 关闭（一键 Mute）；已静音时行内 Pill 显示「已静音」；
    - 若该 Agent 有阻塞中的待处理请求，尝试关闭时立即弹轻提示（或行内禁用提示）「还有 N 条待处理请求，处理完后可一键静音」并附「去处理」按钮直接打开弹窗。
- **`AgentPage.vue`**：
  - 已集成 Agent 详情页顶部紧挨模式选择器，放同一组 **「临时静音此 Agent」** 开关，配完参数即可就地切换。

### 7.3 桌面 Agents 控制台（`AgentsView.vue`）

- 取消 `muteBannerTitle` 仅限多 Mac 才易触达的限制：
  - 本机全局静音时，顶部固定显示静音横幅 +「恢复接管」一键按钮；
  - 本机未全局静音但有部分 Agent 静音时，顶部显示紧凑静音条（如「Codex、Antigravity 已静音」）+ 一键「全部恢复」或点击展开逐个切换；
  - 侧栏工具菜单在单机下也提供快捷「静音 / 离开」入口。

### 7.4 命令行（`src-tauri/src/cli/`）

新增顶层子命令 `AskHuman mute`（简洁直觉，不与 `away` 混淆）：

```bash
AskHuman mute status                  # 查看整机、各 Agent、单会话静音状态（直读 away.json，无 Daemon / Keychain 依赖）
AskHuman mute on                      # 一键静音本机全部 Agent（遇待处理请求拒绝并提示条数）
AskHuman mute off                     # 解除本机全局静音（保留各 Agent 独立静音；--all-agents 可同时清空）
AskHuman mute <agent> on|off          # 一键静音/恢复指定 Agent（如 codex / antigravity / claude）
```

- 在 Agent 进程树内调用 `on` / `off` 一律拒绝（exit 非 0 并说明仅限人类操作）。

### 7.5 手机端（iOS & Android 对齐）

- **Mac 详情页（`MacDetailScreen`）**：
  - 新增 **「Agent 接管」** 分组（仅当 `mac.caps.agentMute` 为真时展示；旧 Mac 显示升级提示）：
    - 顶行开关：**「静音这台 Mac 的全部 Agent」**（`muteAll`）；
    - 下方按 `configuredAgents` 逐行列出该 Mac 已集成的 Agent 独立开关；
    - 手机端直接复用本地已同步的 `inbox` 数据实时计算每个 Agent 的阻塞待处理数（排除 `isNote`）：`> 0` 时该开关显示副文案「收件箱还有 N 条待处理，处理后可静音」，点击直接跳转对应收件箱筛选视图；即使本地与 Mac 存在短暂延迟，Mac 侧 `blockedByPending` 兜底回弹并弹出清晰提示。
- **全局静音状态条**：
  - 当任意在线 Mac 处于全局静音或存在已静音 Agent 时，在 Agents Tab 顶部展示与离开模式（teal 月亮）视觉区分的静音状态条（使用单色 SF Symbol `bell.slash` / Material `NotificationsOff`，遵循 `architecture-invariants.md` 严禁 emoji 规范），点击可展开快捷恢复。

---

## 8. 分期实现与验收计划

### Phase 1：Rust 引擎 + 全拦截点放行 + CLI + 桌面端（首个可日常验证闭环）

1. **引擎与状态**：`daemon/away.rs` 扩展 `muted_agents`、`effective_for`、`is_muted`、`AwayOp::AgentMute`、`AwaySnapshot`（`muted_agents` / `configured_agents` / `blocked`），补全单元测试（含旧 `away.json` 兼容、优先级矩阵、正交记忆）。
2. **Zero-Pending Gate**：`daemon/request.rs` 新增 `blocking_pending_for`；`daemon/runtime/away_ops.rs` 接入闸门校验；`daemon/runtime/mod.rs` 对 `SubmitConfirm` 补齐 Daemon 侧 Mute 复核兜底。
3. **全 Hook 放行**：更新 `context_recovery.rs`、`permissions.rs`、`agents/stop.rs`、`ask_question.rs`、`failure_confirmation.rs`、`away.rs` `judge_task` 及各处单测。
4. **CLI**：新增 `cli/mute_cmd.rs`（含 `invoked_by_agent()` 安全拒止与直读 `status` 测试）。
5. **桌面端**：
   - `app/gui_host.rs` 托盘菜单与静音图标状态 + 单测；
   - `AgentsHubPage.vue` / `AgentPage.vue` / `AgentsView.vue` + i18n（`en` / `zh`）+ Vitest 测试。
6. **Phase 1 验收**：
   - 运行 `node scripts/machine-health.mjs`、`pnpm run typecheck && pnpm test`、`cargo test --manifest-path src-tauri/Cargo.toml`、`cargo clippy --manifest-path src-tauri/Cargo.toml --all-targets -- -D warnings`；
   - 在独立 Dev Worktree 使用 `AskHuman --instance isolated --home <tmp>` 验证：有待处理请求时拒绝静音 → 处理完归零后秒级静音 → Codex `SessionStart` 与 `PermissionRequest` 零弹窗放行 → Antigravity 调 MCP 秒回停用指引 → 解除静音恢复接管。

### Phase 2：`wire-v1` + Mac 互联 + iOS & Android 双向实时同步

1. **跨语言夹具先行**：更新 `ios/Fixtures/wire-v1/messages.json`（覆盖 `away.state` 新字段、`away.set` `muteAll`、`away.agent.set`、`blockedByPending`）。
2. **Rust Gateway & Mac Multiplex**：`ios/wire.rs`、`ios/gateway/mod.rs`、`ios/gateway/peer_host.rs`、`daemon/runtime/ios.rs`、`daemon/runtime/ios_multiplex/` 接入 `Caps.agentMute`、`mutedAgents`、`configuredAgents`、`away.agent.set` 与 `AwayResult::Blocked`。
3. **iOS App**：`AHProtocol`、`AHCore` (`PhoneEngine+Away.swift`)、`MacDetailScreen.swift`、静音状态条与 `swift test`。
4. **Android App**：`core-protocol`、`core-engine`、`feature-macs-settings` (`MacDetailScreen.kt`)、静音状态条与 `./gradlew test testDebugUnitTest assembleDebug`。
5. **Phase 2 验收**：全平台单测 + 夹具测试 + 实机 / 模拟器桌面 ↔ 手机双向秒级同步验证。

---

## 9. 明确不做的事（Non-goals）

- **不自动取消、拒批或强行替答在途阻塞请求**：始终遵循 Zero-Pending Gate，把决策权留给人类。
- **不删改或热卸载任何宿主文件**（包括 Antigravity 插件 `rules/AGENTS.md`）：确保一键 Mute 绝对安全、无文件冲突、无重启成本。
- **不在手机端提供修改 Agent 集成模式（`none`/`cli`/`mcp`）或安装卸载插件的能力**：这些属于本机文件变更，仍由桌面端设置页 / CLI 负责；手机端只管运行时接管开关。
- **不做定时自动恢复 Mute（如「静音 1 小时」）**：先保持模型极简，后续有明确需求再作为独立增强评估。
- **不在偏好同步（`preferences_sync` 的 iCloud Drive 文件夹）中同步静音状态**：静音是每台主机的实时运行态，只走实时通道（`away.json` + `wire-v1`），避免多台 Mac 互相覆盖静音状态。
