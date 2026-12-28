//! Preflight and live Rex startup blocker detection for CLI Agent launches (especially Codex CLI
//! `startup/trust` and `startup/hooks` prompts before `SessionStart` fires).

use std::collections::BTreeMap;
use std::path::{Path, PathBuf};

use crate::agents::AgentKind;
use crate::i18n::Lang;

use super::agent_launch::LaunchRecord;
use super::agent_permission;
use super::rex_terminal;

/// Why a freshly opened CLI Agent terminal has not fired `SessionStart` yet.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum StartupBlocker {
    /// Codex CLI is waiting for workspace trust (`startup/trust`: "Trust this folder?").
    CodexTrust,
    /// Codex CLI is waiting for hooks review (`startup/hooks`: "Hooks need review").
    CodexHooks,
    /// Static preflight found both an untrusted folder and untrusted hooks (trust comes first).
    CodexTrustAndHooks,
    /// Rex `program_status` reported `state == "blocked"` on the newly launched terminal tab.
    TerminalBlocked,
}

impl StartupBlocker {
    /// Wire reason code shared across Gateway, Desktop UI, iOS, and Android.
    pub fn reason_code(self) -> &'static str {
        match self {
            Self::CodexTrust => "codexTrust",
            Self::CodexHooks => "codexHooks",
            Self::CodexTrustAndHooks => "codexTrustAndHooks",
            Self::TerminalBlocked => "terminalBlocked",
        }
    }

    /// Concise IM message sent immediately when a blocker is detected while waiting for session start.
    pub fn im_waiting_hint(self, lang: Lang) -> String {
        match (self, lang) {
            (Self::CodexTrust, Lang::Zh) => {
                "提示：当前目录尚未加入 Codex 信任列表，Codex 正在等待你确认「Trust this folder」，在 Mac 终端确认后将自动继续。"
            }
            (Self::CodexTrust, Lang::En) => {
                "Note: This workspace is not trusted by Codex yet. Confirm “Trust this folder” in the Mac terminal to continue."
            }
            (Self::CodexHooks, Lang::Zh) => {
                "提示：Codex 检测到新增或变更的 Hook，正在等待你确认「Hooks need review」，在 Mac 终端确认后将自动继续。"
            }
            (Self::CodexHooks, Lang::En) => {
                "Note: Codex found new or changed hooks and is waiting for “Hooks need review” confirmation in the Mac terminal."
            }
            (Self::CodexTrustAndHooks, Lang::Zh) => {
                "提示：Codex 需要你先在 Mac 终端依次确认「信任目录」和「Hooks 审核」，确认后将自动继续。"
            }
            (Self::CodexTrustAndHooks, Lang::En) => {
                "Note: Codex needs you to confirm folder trust and hooks review in the Mac terminal before starting."
            }
            (Self::TerminalBlocked, Lang::Zh) => {
                "提示：Mac 终端里的 Agent 正在等待你手动确认提示，确认后将自动继续。"
            }
            (Self::TerminalBlocked, Lang::En) => {
                "Note: The Agent in your Mac terminal is waiting for a confirmation prompt before it can start."
            }
        }
        .to_string()
    }

    /// Localized IM timeout explanation when the 60s launch watch expires while still blocked.
    pub fn im_unmatched_hint(self, lang: Lang, is_fork: bool) -> String {
        let base = match (self, lang) {
            (Self::CodexTrust, Lang::Zh) => {
                "60 秒内未检测到会话：Codex 正在 Mac 终端等待你确认「信任此目录（Trust this folder）」，请在 Mac 上确认。"
            }
            (Self::CodexTrust, Lang::En) => {
                "No session started within 60 seconds: Codex is waiting for “Trust this folder” confirmation in the Mac terminal."
            }
            (Self::CodexHooks, Lang::Zh) => {
                "60 秒内未检测到会话：Codex 正在 Mac 终端等待你确认「Hooks 审核（Hooks need review）」，请在 Mac 上确认。"
            }
            (Self::CodexHooks, Lang::En) => {
                "No session started within 60 seconds: Codex is waiting for “Hooks need review” confirmation in the Mac terminal."
            }
            (Self::CodexTrustAndHooks, Lang::Zh) => {
                "60 秒内未检测到会话：Codex 正在 Mac 终端等待你确认「信任此目录」及「Hooks 审核」，请在 Mac 上确认。"
            }
            (Self::CodexTrustAndHooks, Lang::En) => {
                "No session started within 60 seconds: Codex is waiting for folder trust and hooks review in the Mac terminal."
            }
            (Self::TerminalBlocked, Lang::Zh) => {
                "60 秒内未检测到会话：Mac 终端中的 Agent 正在等待你确认启动提示，请在 Mac 上查看。"
            }
            (Self::TerminalBlocked, Lang::En) => {
                "No session started within 60 seconds: the Agent in your Mac terminal is waiting for input."
            }
        };
        if is_fork {
            match lang {
                Lang::Zh => format!("{base}（确认前无法记录分叉父子关系或自动关注；任务不会被终止。）"),
                Lang::En => format!("{base} (Fork lineage and automatic watch cannot be recorded until confirmed; the task was not stopped.)"),
            }
        } else {
            base.to_string()
        }
    }
}

/// Resolve the Codex home directory for a launch record (`CODEX_HOME` override or primary `~/.codex`).
pub fn resolve_codex_home(launch_env: &BTreeMap<String, String>) -> PathBuf {
    launch_env
        .get("CODEX_HOME")
        .map(|s| s.trim())
        .filter(|s| !s.is_empty())
        .map(PathBuf::from)
        .unwrap_or_else(crate::paths::codex_dir)
}

fn cwd_or_git_root_trusted(codex_home: &Path, cwd: &Path) -> bool {
    if crate::permission_memory::codex_project_trusted(codex_home, cwd) {
        return true;
    }
    // Codex keys repository trust by the git root when launching from a subdirectory inside a repo.
    if let Some(root) = crate::project::git_root(cwd) {
        if root != cwd && crate::permission_memory::codex_project_trusted(codex_home, &root) {
            return true;
        }
    }
    false
}

/// Inspect Codex configuration and hook files on disk before opening a terminal launch.
pub fn inspect_preflight_at(codex_home: &Path, cwd: &Path) -> Option<StartupBlocker> {
    let untrusted_folder = !cwd_or_git_root_trusted(codex_home, cwd);
    let config_toml = codex_home.join("config.toml");
    let user_hooks = codex_home.join("hooks.json");
    let user_hooks_untrusted =
        agent_permission::codex_has_untrusted_hooks_at(&user_hooks, &config_toml).unwrap_or(false);
    let project_hooks = cwd.join(".codex").join("hooks.json");
    let project_hooks_untrusted = project_hooks != user_hooks
        && agent_permission::codex_has_untrusted_hooks_at(&project_hooks, &config_toml)
            .unwrap_or(false);
    let untrusted_hooks = user_hooks_untrusted || project_hooks_untrusted;
    match (untrusted_folder, untrusted_hooks) {
        (true, true) => Some(StartupBlocker::CodexTrustAndHooks),
        (true, false) => Some(StartupBlocker::CodexTrust),
        (false, true) => Some(StartupBlocker::CodexHooks),
        (false, false) => None,
    }
}

/// Preflight check for a [`LaunchRecord`]. Only Codex CLI currently exhibits startup trust gates.
pub fn inspect_record(record: &LaunchRecord) -> Option<StartupBlocker> {
    if record.kind != AgentKind::Codex {
        return None;
    }
    let codex_home = resolve_codex_home(&record.launch_env);
    inspect_preflight_at(&codex_home, Path::new(&record.cwd))
}

/// Classify a startup blocker from live Rex `program_status` records on a newly created block.
pub(crate) fn from_rex_statuses(
    kind: AgentKind,
    statuses: &[rex_terminal::Status],
) -> Option<StartupBlocker> {
    let expected_app = kind.as_str();
    let mut saw_hooks = false;
    let mut saw_other = false;
    for status in statuses {
        if status.state != "blocked" {
            continue;
        }
        if let Some(actual) = status.app.as_deref() {
            if !actual.eq_ignore_ascii_case(expected_app) {
                continue;
            }
        }
        match status.id.as_deref() {
            Some("startup/trust") => return Some(StartupBlocker::CodexTrust),
            Some("startup/hooks") => saw_hooks = true,
            _ => saw_other = true,
        }
    }
    if saw_hooks {
        Some(StartupBlocker::CodexHooks)
    } else if saw_other {
        Some(StartupBlocker::TerminalBlocked)
    } else {
        None
    }
}

/// Query a Rex `(session_id, block_id)` pair for a startup blocker without mutating terminal state.
#[cfg(target_os = "macos")]
pub(crate) async fn inspect_rex_block(
    kind: AgentKind,
    session_id: &str,
    block_id: &str,
) -> Option<StartupBlocker> {
    use rex_terminal::Block as _;
    let block = rex_terminal::RexBlock::from_ids(session_id, block_id).ok()?;
    let statuses = block.statuses().await.ok()?;
    from_rex_statuses(kind, &statuses)
}

#[cfg(not(target_os = "macos"))]
pub(crate) async fn inspect_rex_block(
    _kind: AgentKind,
    _session_id: &str,
    _block_id: &str,
) -> Option<StartupBlocker> {
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    fn write_hooks_and_trust(dir: &Path, trust_folder: Option<&Path>, trust_hook: bool) {
        let hook_cmd = "echo hi";
        let hooks_path = dir.join("hooks.json");
        let hooks_json = serde_json::json!({
            "hooks": {
                "SessionStart": [{
                    "hooks": [{
                        "type": "command",
                        "command": hook_cmd,
                        "timeout": 30
                    }]
                }]
            }
        });
        std::fs::write(&hooks_path, hooks_json.to_string()).unwrap();

        let mut config = String::new();
        if let Some(folder) = trust_folder {
            config.push_str(&format!(
                "[projects.\"{}\"]\ntrust_level = \"trusted\"\n",
                folder.to_string_lossy()
            ));
        }
        std::fs::write(dir.join("config.toml"), &config).unwrap();
        if trust_hook {
            let text = std::fs::read_to_string(&hooks_path).unwrap();
            agent_permission::reconcile_codex_trust_at(
                &hooks_path,
                &dir.join("config.toml"),
                "{}",
                &text,
                &[hook_cmd],
            )
            .unwrap();
        }
    }

    #[test]
    fn preflight_detects_untrusted_folder_untrusted_hooks_and_combined() {
        let tmp = tempfile::tempdir().unwrap();
        let codex_home = tmp.path().join("codex-home");
        let workspace = tmp.path().join("repo");
        std::fs::create_dir_all(&codex_home).unwrap();
        std::fs::create_dir_all(&workspace).unwrap();
        let canonical_ws = std::fs::canonicalize(&workspace).unwrap();

        // Untrusted folder AND untrusted hook.
        write_hooks_and_trust(&codex_home, None, false);
        assert_eq!(
            inspect_preflight_at(&codex_home, &workspace),
            Some(StartupBlocker::CodexTrustAndHooks)
        );

        // Trust folder only -> still detects untrusted hook.
        write_hooks_and_trust(&codex_home, Some(&canonical_ws), false);
        assert_eq!(
            inspect_preflight_at(&codex_home, &workspace),
            Some(StartupBlocker::CodexHooks)
        );

        // Untrusted folder with trusted hook -> detects folder trust only.
        write_hooks_and_trust(&codex_home, None, true);
        assert_eq!(
            inspect_preflight_at(&codex_home, &workspace),
            Some(StartupBlocker::CodexTrust)
        );

        // Both trusted -> clean!
        write_hooks_and_trust(&codex_home, Some(&canonical_ws), true);
        assert_eq!(inspect_preflight_at(&codex_home, &workspace), None);
    }

    #[test]
    fn preflight_respects_disabled_hooks_feature_and_project_hooks() {
        let tmp = tempfile::tempdir().unwrap();
        let codex_home = tmp.path().join("codex-home");
        let workspace = tmp.path().join("repo");
        std::fs::create_dir_all(&codex_home).unwrap();
        std::fs::create_dir_all(workspace.join(".codex")).unwrap();
        let canonical_ws = std::fs::canonicalize(&workspace).unwrap();

        // Trusted workspace, untrusted project-level hook.
        std::fs::write(
            codex_home.join("config.toml"),
            format!(
                "[projects.\"{}\"]\ntrust_level = \"trusted\"\n",
                canonical_ws.to_string_lossy()
            ),
        )
        .unwrap();
        std::fs::write(
            workspace.join(".codex/hooks.json"),
            r#"{"hooks":{"Stop":[{"hooks":[{"type":"command","command":"project-hook"}]}]}}"#,
        )
        .unwrap();
        assert_eq!(
            inspect_preflight_at(&codex_home, &workspace),
            Some(StartupBlocker::CodexHooks)
        );

        // When [features].hooks = false, hooks review prompt won't trigger.
        std::fs::write(
            codex_home.join("config.toml"),
            format!(
                "[features]\nhooks = false\n[projects.\"{}\"]\ntrust_level = \"trusted\"\n",
                canonical_ws.to_string_lossy()
            ),
        )
        .unwrap();
        assert_eq!(inspect_preflight_at(&codex_home, &workspace), None);
    }

    #[test]
    fn preflight_recognizes_trusted_git_root_for_subdirectory() {
        let tmp = tempfile::tempdir().unwrap();
        let codex_home = tmp.path().join("codex-home");
        let repo = tmp.path().join("repo");
        let subdir = repo.join("packages/app");
        std::fs::create_dir_all(&codex_home).unwrap();
        std::fs::create_dir_all(repo.join(".git")).unwrap();
        std::fs::create_dir_all(&subdir).unwrap();
        let canonical_repo = std::fs::canonicalize(&repo).unwrap();
        std::fs::write(
            codex_home.join("config.toml"),
            format!(
                "[projects.\"{}\"]\ntrust_level = \"trusted\"\n",
                canonical_repo.to_string_lossy()
            ),
        )
        .unwrap();
        assert_eq!(inspect_preflight_at(&codex_home, &subdir), None);
    }

    #[test]
    fn from_rex_statuses_classifies_startup_blockers() {
        let trust = rex_terminal::Status {
            state: "blocked".into(),
            owner_pid: Some(123),
            id: Some("startup/trust".into()),
            kind: Some("permission".into()),
            app: Some("codex".into()),
        };
        let hooks = rex_terminal::Status {
            state: "blocked".into(),
            owner_pid: Some(123),
            id: Some("startup/hooks".into()),
            kind: Some("permission".into()),
            app: Some("codex".into()),
        };
        let idle = rex_terminal::Status {
            state: "idle".into(),
            owner_pid: Some(123),
            id: None,
            kind: None,
            app: Some("codex".into()),
        };
        let other = rex_terminal::Status {
            state: "blocked".into(),
            owner_pid: Some(123),
            id: Some("custom/prompt".into()),
            kind: Some("permission".into()),
            app: Some("codex".into()),
        };

        assert_eq!(from_rex_statuses(AgentKind::Codex, &[idle]), None);
        assert_eq!(
            from_rex_statuses(AgentKind::Codex, &[hooks.clone(), trust]),
            Some(StartupBlocker::CodexTrust)
        );
        assert_eq!(
            from_rex_statuses(AgentKind::Codex, &[hooks]),
            Some(StartupBlocker::CodexHooks)
        );
        assert_eq!(
            from_rex_statuses(AgentKind::Codex, &[other]),
            Some(StartupBlocker::TerminalBlocked)
        );
    }
}
