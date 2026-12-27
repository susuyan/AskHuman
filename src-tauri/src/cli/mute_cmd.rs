//! Local host and per-Agent mute controls. Only the daemon writes the state file.

use super::{cfgio, print_line};
use crate::agents::AgentKind;
use crate::daemon::away::{
    read_state_file_at, AwayOp, AwaySnapshot, AwayState, GlobalMode, MuteBlocked, SessionMode,
};
use crate::i18n::{self, Lang};
use std::path::Path;
use std::process::exit;

#[derive(Debug, PartialEq, Eq)]
enum Command {
    Status,
    On,
    Off { all_agents: bool },
    Agent { kind: AgentKind, muted: bool },
}

fn parse(args: &[String]) -> Option<Command> {
    match args {
        [] => Some(Command::Status),
        [word] if word == "status" => Some(Command::Status),
        [word] if word == "on" => Some(Command::On),
        [word] if word == "off" => Some(Command::Off { all_agents: false }),
        [word, flag] if word == "off" && flag == "--all-agents" => {
            Some(Command::Off { all_agents: true })
        }
        [agent, setting] if matches!(setting.as_str(), "on" | "off") => Some(Command::Agent {
            kind: AgentKind::parse(agent)?,
            muted: setting == "on",
        }),
        _ => None,
    }
}

pub(super) fn usage(lang: Lang) -> String {
    cfgio::t(
        lang,
        "AskHuman mute [status]\nAskHuman mute on\nAskHuman mute off [--all-agents]\nAskHuman mute <agent> on|off\nOnly the user can change mute settings. Use --all-agents to clear individual Agent mutes too.",
        "AskHuman mute [status]\nAskHuman mute on\nAskHuman mute off [--all-agents]\nAskHuman mute <agent> on|off\n只有用户可以更改静音设置。加 --all-agents 可同时解除各 Agent 的单独静音。",
    )
}

fn status(state: &AwayState, lang: Lang) -> String {
    let host = if state.is_global_muted() {
        cfgio::t(lang, "Host mute: on", "本机静音：已开启")
    } else {
        cfgio::t(lang, "Host mute: off", "本机静音：未开启")
    };
    let list = |names: Vec<&str>| {
        if names.is_empty() {
            cfgio::t(lang, "none", "无")
        } else {
            names.join(if lang == Lang::Zh { "、" } else { ", " })
        }
    };
    let agents = list(
        AgentKind::ALL
            .into_iter()
            .filter(|&kind| state.is_agent_muted(kind))
            .map(AgentKind::as_str)
            .collect(),
    );
    let sessions = list(
        state
            .sessions
            .iter()
            .filter(|(_, entry)| entry.mode == SessionMode::Mute)
            .map(|(key, _)| key.as_str())
            .collect(),
    );
    cfgio::t(
        lang,
        &format!("{host}\nMuted agents: {agents}\nMuted sessions: {sessions}"),
        &format!("{host}\n单独静音的 Agent：{agents}\n单独静音的会话：{sessions}"),
    )
}

pub(super) fn blocked_message(blocked: &MuteBlocked, lang: Lang) -> String {
    if blocked.reason.as_deref() == Some("restoring") {
        return cfgio::t(
            lang,
            "Cannot mute. The daemon is still restoring pending requests.",
            "暂时无法静音，守护进程仍在恢复待处理请求。",
        );
    }
    let count = blocked.count;
    let owners = if blocked.agents.is_empty() {
        String::new()
    } else {
        format!(" ({})", blocked.agents.join(", "))
    };
    let noun = if count == 1 { "request" } else { "requests" };
    cfgio::t(
        lang,
        &format!("Cannot mute. Resolve {count} pending {noun}{owners} first."),
        &format!("暂时无法静音，请先处理 {count} 条待处理请求{owners}。"),
    )
}

fn execute(
    command: Command,
    lang: Lang,
    path: &Path,
    by_agent: impl FnOnce() -> bool,
    send: impl FnOnce(AwayOp) -> Result<AwaySnapshot, String>,
) -> Result<String, String> {
    if command != Command::Status && by_agent() {
        return Err(cfgio::t(
            lang,
            "Only the user can change mute settings. Run this command outside the Agent.",
            "只有用户可以更改静音设置，请在 Agent 进程外运行此命令。",
        ));
    }
    let apply = |op| {
        let snapshot = send(op)?;
        match &snapshot.blocked {
            Some(blocked) => Err(blocked_message(blocked, lang)),
            None => Ok(snapshot),
        }
    };
    match command {
        Command::Status => Ok(status(&read_state_file_at(path), lang)),
        Command::On => {
            apply(AwayOp::SetGlobal {
                mode: GlobalMode::Mute,
                note: None,
            })?;
            Ok(cfgio::t(lang, "Host mute is on.", "已开启本机静音。"))
        }
        Command::Off { all_agents } => {
            apply(AwayOp::EndMute { all_agents })?;
            if all_agents {
                Ok(cfgio::t(
                    lang,
                    "Host and Agent mutes are off.",
                    "已解除本机和各 Agent 的静音。",
                ))
            } else {
                Ok(cfgio::t(lang, "Host mute is off.", "已解除本机静音。"))
            }
        }
        Command::Agent { kind, muted } => {
            apply(AwayOp::AgentMute {
                agent: kind.as_str().into(),
                muted,
            })?;
            let name = kind.label();
            Ok(if muted {
                cfgio::t(
                    lang,
                    &format!("Mute is on for {name}."),
                    &format!("已开启 {name} 的单独静音。"),
                )
            } else {
                cfgio::t(
                    lang,
                    &format!("Mute is off for {name}."),
                    &format!("已解除 {name} 的单独静音。"),
                )
            })
        }
    }
}

pub(super) fn dispatch(args: &[String], lang: Lang) -> ! {
    if super::help::subcommand_help_requested(args) {
        print_line(&usage(lang));
        exit(0);
    }
    let result = parse(args).ok_or_else(|| usage(lang)).and_then(|command| {
        execute(
            command,
            lang,
            &crate::paths::away_file(),
            super::away_cmd::invoked_by_agent,
            |op| cfgio::block_on(crate::client::away_op(op)),
        )
    });
    match result {
        Ok(message) => {
            print_line(&message);
            exit(0);
        }
        Err(error) => {
            eprintln!("{}{}", i18n::err_prefix(lang), error);
            exit(1);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::daemon::away::{AwayEngine, SessionSetting};

    fn parse_words(words: &[&str]) -> Option<Command> {
        parse(&words.iter().map(|s| s.to_string()).collect::<Vec<_>>())
    }

    #[test]
    fn parses_only_supported_commands_and_canonicalizes_agents() {
        assert_eq!(parse_words(&[]), Some(Command::Status));
        assert_eq!(parse_words(&["status"]), Some(Command::Status));
        assert_eq!(parse_words(&["on"]), Some(Command::On));
        assert_eq!(
            parse_words(&["off"]),
            Some(Command::Off { all_agents: false })
        );
        assert_eq!(
            parse_words(&["off", "--all-agents"]),
            Some(Command::Off { all_agents: true })
        );
        for kind in AgentKind::ALL {
            for (word, muted) in [("on", true), ("off", false)] {
                assert_eq!(
                    parse_words(&[&kind.as_str().to_uppercase(), word]),
                    Some(Command::Agent { kind, muted })
                );
            }
        }
        for words in [
            &["unknown", "on"][..],
            &["codex"],
            &["codex", "status"],
            &["on", "--all-agents"],
            &["off", "--here"],
            &["status", "now"],
            &["codex", "off", "--all-agents"],
            &["--all-agents", "off"],
            &["off", "--all-agents", "--all-agents"],
        ] {
            assert_eq!(parse_words(words), None, "{words:?}");
        }
    }

    #[test]
    fn every_write_is_refused_inside_an_agent_before_ipc() {
        for words in [
            &["on"][..],
            &["off"],
            &["off", "--all-agents"],
            &["codex", "on"],
            &["claude", "off"],
        ] {
            let error = execute(
                parse_words(words).unwrap(),
                Lang::En,
                Path::new("unused"),
                || true,
                |_| panic!("an Agent must not write"),
            )
            .unwrap_err();
            assert!(error.contains("Only the user"), "{words:?}");
        }
    }

    #[test]
    fn status_reads_the_file_without_looking_up_the_caller_or_contacting_the_daemon() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("away.json");
        let read = |lang| {
            execute(
                Command::Status,
                lang,
                &path,
                || panic!("process lookup"),
                |_| panic!("IPC"),
            )
            .unwrap()
        };
        assert_eq!(
            read(Lang::En),
            "Host mute: off\nMuted agents: none\nMuted sessions: none"
        );
        std::fs::write(&path, r#"{"version":1,"global":{"sinceMs":1}}"#).unwrap();
        assert!(read(Lang::En).starts_with("Host mute: off"));
        std::fs::write(
            &path,
            r#"{
            "version":1,"global":{"sinceMs":1,"muteAll":true},
            "mutedAgents":{"codex":{"sinceMs":2},"antigravity":{"sinceMs":3}},
            "sessions":{"sid:a":{"mode":"away","sinceMs":4},"sid:b":{"mode":"mute","sinceMs":5},
                        "mcp:c":{"mode":"mute","sinceMs":6}}
        }"#,
        )
        .unwrap();
        assert_eq!(
            read(Lang::En),
            "Host mute: on\nMuted agents: codex, antigravity\nMuted sessions: mcp:c, sid:b"
        );
        assert_eq!(
            read(Lang::Zh),
            "本机静音：已开启\n单独静音的 Agent：codex、antigravity\n单独静音的会话：mcp:c、sid:b"
        );
    }

    #[test]
    fn only_all_agents_clears_individual_mutes_and_never_clears_sessions() {
        let engine = AwayEngine::in_memory();
        let run = |words: &[&str]| {
            execute(
                parse_words(words).unwrap(),
                Lang::En,
                Path::new("unused"),
                || false,
                |op| Ok(engine.apply(&op, 1).snapshot),
            )
            .unwrap()
        };
        engine.apply(
            &AwayOp::Session {
                session_key: "sid:a".into(),
                setting: SessionSetting::Mute,
                note: None,
            },
            1,
        );
        run(&["codex", "on"]);
        run(&["antigravity", "on"]);
        run(&["codex", "off"]);
        assert!(!engine.snapshot().is_agent_muted("codex"));
        assert!(engine.snapshot().is_agent_muted("antigravity"));
        run(&["codex", "on"]);
        run(&["on"]);
        assert!(engine.snapshot().is_global_muted());
        run(&["off"]);
        assert!(!engine.snapshot().is_global_muted());
        assert_eq!(engine.snapshot().muted_agents.len(), 2);
        engine.apply(&AwayOp::Start { note: None }, 2);
        run(&["off", "--all-agents"]);
        assert!(engine.any_away());
        assert!(!engine.snapshot().has_any_mute());
        assert_eq!(
            engine.snapshot().session_mode("sid:a"),
            Some(SessionMode::Mute)
        );
    }

    #[test]
    fn recovery_refusal_does_not_report_zero_pending_requests() {
        let blocked = MuteBlocked {
            reason: Some("restoring".into()),
            count: 0,
            agents: vec![],
            first_request_id: None,
        };
        assert!(blocked_message(&blocked, Lang::En).contains("still restoring"));
        assert!(blocked_message(&blocked, Lang::Zh).contains("恢复"));
    }

    #[test]
    fn blocked_writes_report_the_count_and_agents() {
        for words in [&["on"][..], &["codex", "on"]] {
            let error = execute(
                parse_words(words).unwrap(),
                Lang::En,
                Path::new("unused"),
                || false,
                |_| {
                    Ok(AwaySnapshot {
                        blocked: Some(MuteBlocked {
                            reason: None,
                            count: 2,
                            agents: vec!["codex".into()],
                            first_request_id: Some("r".into()),
                        }),
                        ..Default::default()
                    })
                },
            )
            .unwrap_err();
            assert!(error.contains("2 pending requests") && error.contains("codex"));
        }
    }
}
