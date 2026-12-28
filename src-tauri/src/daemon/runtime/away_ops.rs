//! Daemon-side glue of away mode and mute (`docs/specs/special-replies.md`): the automatic reply
//! to a question, the operations every surface sends, the directive that travels with an answer,
//! and the fan-out of a change. The decisions themselves live in `daemon::away`.

use super::*;
use crate::app::RenderOutcome;
use crate::cli::output;
use crate::daemon::away::{self, AutoReply, AwayOp, AwaySnapshot};
use crate::daemon::request::MuteTarget;
use crate::integrations::{agent_lifecycle, agent_mode};

/// Read the integration files at startup and after an explicit refresh from a local client.
pub(super) fn configured_agents() -> Vec<String> {
    // A project Dev daemon must never inspect the user's ordinary integration files.
    if crate::development::session::requires_test_profile() {
        return Vec::new();
    }
    AgentKind::ALL
        .into_iter()
        .filter(|&kind| {
            agent_mode::current(agent_lifecycle::target_for_kind(kind)) != agent_mode::Mode::None
        })
        .map(|kind| kind.as_str().to_owned())
        .collect()
}

/// The phone gateway reads this on each tick. Keep it in memory.
pub(super) fn away_snapshot_light(state: &Arc<ServerState>) -> AwaySnapshot {
    let mut snapshot = state.away.snapshot();
    snapshot.configured_agents = state.configured_agents.lock().unwrap().clone();
    snapshot.escalated_waiting = state.registry.escalated_waiting() as u32;
    snapshot
}

pub(super) fn away_snapshot(state: &Arc<ServerState>) -> AwaySnapshot {
    let mut snapshot = away_snapshot_light(state);
    snapshot.pending_blocks = state.registry.blocking_pending_summary();
    snapshot
}

/// Use the same emptiness check as the tray, including configured agents and pending blocks.
pub(super) fn away_for_frame(state: &Arc<ServerState>) -> Option<AwaySnapshot> {
    let snapshot = away_snapshot(state);
    (!snapshot.is_empty()).then_some(snapshot)
}

/// Fan-out after the away state changed: the console and the menu bar rebuild their pictures.
pub(super) fn broadcast_away(state: &Arc<ServerState>) {
    broadcast_agents_state(state);
}

/// Applies one operation from a surface (tray, console, phone, CLI) and returns the new picture.
pub(super) fn apply_away_op(state: &Arc<ServerState>, op: &AwayOp) -> AwaySnapshot {
    if matches!(op, AwayOp::State) {
        let agents = configured_agents();
        let mut cached = state.configured_agents.lock().unwrap();
        let changed = *cached != agents;
        *cached = agents;
        drop(cached);
        if changed {
            broadcast_away(state);
        }
        return away_snapshot(state);
    }
    let target = match op {
        AwayOp::SetGlobal {
            mode: away::GlobalMode::Mute,
            ..
        } => Some(MuteTarget::Host),
        AwayOp::AgentMute { agent, muted: true } => AgentKind::parse(agent).map(MuteTarget::Agent),
        _ => None,
    };
    let (outcome, unmuted) = {
        // Registration and supervisor handoff use the same lock as the pending check.
        let routing = state.collab_supervision.routing.lock().unwrap();
        let blocked = target.and_then(|target| {
            if state.recovery.as_ref().is_some_and(|r| r.is_restoring()) {
                Some(away::MuteBlocked {
                    reason: Some("restoring".into()),
                    count: 0,
                    agents: Vec::new(),
                    first_request_id: None,
                })
            } else {
                state.registry.blocking_pending_for(target)
            }
        });
        if let Some(blocked) = blocked {
            drop(routing);
            let mut snapshot = away_snapshot(state);
            snapshot.blocked = Some(blocked);
            return snapshot;
        }
        let mut muted = if target.is_some() {
            Vec::new()
        } else {
            state
                .agents
                .listed_sessions()
                .into_iter()
                .filter(|(kind, sid)| {
                    state.away.is_muted(Some(*kind), Some(sid))
                        && state.agents.has_active_session(*kind, sid)
                })
                .collect()
        };
        let outcome = state.away.apply(op, now_ms());
        muted.retain(|(kind, sid)| !state.away.is_muted(Some(*kind), Some(sid)));
        (outcome, muted)
    };
    if outcome.changed {
        log(&format!("away state changed by {op:?}"));
        if !unmuted.is_empty() {
            let snapshot = state.agents.snapshot();
            for (kind, sid) in unmuted {
                if let Some(record) = snapshot.as_array().and_then(|rows| {
                    rows.iter()
                        .find(|r| r["kind"] == kind.as_str() && r["sessionId"] == sid)
                }) {
                    queue_unmute_notice(state, record, &sid);
                }
            }
        }
        broadcast_away(state);
    }
    away_snapshot(state)
}

pub(super) async fn target_away(
    state: &Arc<ServerState>,
    scope: ipc::AwayScope,
    id: &str,
    op: crate::daemon::away::AwayOp,
) -> std::collections::BTreeMap<String, ipc::AwayResult> {
    let mut results = std::collections::BTreeMap::new();
    if matches!(&scope, ipc::AwayScope::AllAway) && op != AwayOp::End {
        let lang = Lang::resolve(&state.config_snapshot().general.language);
        results.insert(
            "allAway".into(),
            ipc::AwayResult::Failed(crate::i18n::tr(lang, "away.endOnly").into()),
        );
        return results;
    }
    if matches!(&scope, ipc::AwayScope::Local | ipc::AwayScope::AllOnline)
        || (matches!(&scope, ipc::AwayScope::AllAway) && state.away.any_away())
    {
        let snapshot = apply_away_op(state, &op);
        let result = match snapshot.blocked {
            Some(blocked) => ipc::AwayResult::Blocked(blocked),
            None => snapshot.into(),
        };
        results.insert("local".into(), result);
    }
    let g = ios_gateway(state);
    let hosts = match scope {
        ipc::AwayScope::Local => return results,
        ipc::AwayScope::Host(host) => vec![host],
        ipc::AwayScope::AllAway => state.remote.away_host_ids(),
        ipc::AwayScope::AllOnline => {
            let mut hosts: std::collections::BTreeSet<_> =
                state.remote.host_ids().into_iter().collect();
            match crate::ios::multiplex::store::load(&state.remote.store_dir) {
                Ok(mesh) => hosts.extend(
                    mesh.peers
                        .into_values()
                        .filter(|p| p.state == crate::ios::multiplex::store::PeerState::Active)
                        .map(|p| p.host_id),
                ),
                Err(e) => {
                    results.insert("allOnline".into(), ipc::AwayResult::Failed(e));
                }
            }
            hosts.into_iter().collect()
        }
    };
    results.extend(ios_multiplex::apply_remote_away(state, hosts, g, id, &op).await);
    results
}

/// Tells a session it may use AskHuman again, through the interject queue only (spec D15): a
/// message sent through another channel could start a new billed turn. A session without an Agent
/// session id (MCP instance keys) has no queue and is simply no longer intercepted.
fn queue_unmute_notice(state: &Arc<ServerState>, record: &serde_json::Value, session_id: &str) {
    use crate::agents::messenger::{MessageRequest, Sender};
    let Some(messenger) = agent_control::messenger(state, record, &|_, _| false) else {
        return;
    };
    let sender = Sender::SystemNotice {
        code: "unmute".into(),
    };
    if let Ok(adapter) = messenger.can_send(&sender) {
        let request = MessageRequest::new(
            messenger.kind,
            session_id,
            sender,
            away::UNMUTE_NOTICE,
            vec![],
        );
        if let Some(crate::agents::messenger::DeliveryOutcome::Rejected { reason }) =
            adapter.send_hook(&request, &state.interject)
        {
            log(&format!("cannot queue unmute notice: {reason}"))
        }
    }
}

/// The user asked this session to ask them (tray "Ask Me Now"): its next question is delivered
/// even while away (spec N2). Called for every appended interjection; only the fixed text counts.
pub(super) fn note_requested_ask(state: &Arc<ServerState>, session_id: &str, text: &str) {
    if text.trim() == away::QUICK_ASK_TEXT {
        state
            .away
            .arm_requested_ask(&away::sid_key(session_id), now_ms());
    }
}

/// An Agent session ended: its override and counters go away with it.
pub(super) fn session_ended(state: &Arc<ServerState>, session_id: &str) {
    if state.away.session_ended(&away::sid_key(session_id)) {
        broadcast_away(state);
    }
}

/// Periodic housekeeping (the 15 second agents tick): overrides of sessions nobody has heard of
/// for days are dropped, in case a session end was missed.
pub(super) fn sweep(state: &Arc<ServerState>) {
    let active: Vec<String> = state
        .agents
        .active_session_ids()
        .iter()
        .map(|id| away::sid_key(id))
        .collect();
    if state.away.sweep(&active, now_ms()) {
        broadcast_away(state);
    }
}

/// Recheck mute at registration after asynchronous routing. An ordinary away verdict already
/// consumed its escalation or requested-ask allowance, so only a muted ask is judged again.
pub(super) fn mute_at_admission(state: &ServerState, task: &TaskRequest) -> Option<AutoReply> {
    let kind = task.agent_kind.as_deref().and_then(AgentKind::parse);
    if !state.away.is_muted(kind, task.agent_session_id.as_deref()) {
        return None;
    }
    if task.stop_confirmation
        || crate::agents::failure::is_card_id(task.native_request_id.as_deref())
    {
        // These hooks treat an automatic reply as a silent end, never as a continuation.
        return Some(AutoReply {
            kind: away::AutoKind::Mute,
            text: away::guidance(away::AutoKind::Mute, false, None, Lang::resolve(&task.lang)),
        });
    }
    match state.away.judge_task(task, now_ms()) {
        away::Verdict::Reply(reply) => Some(reply),
        _ => None,
    }
}

/// Answers a question on the user's behalf: the Agent gets the guidance as its result, the user is
/// not interrupted. Same wire path as a replayed answer (`Accepted` + `Final`, exit code 0). The
/// exchange goes into the reply history (spec D13); it never fires the `ask-received` hook and
/// never enters the replay cache (spec N4).
pub(super) async fn finish_auto_reply(
    state: &Arc<ServerState>,
    task: &TaskRequest,
    reply: AutoReply,
    w: &mut Writer,
) {
    let request_id = uuid::Uuid::new_v4().to_string();
    let json = task.output_format == crate::models::OutputFormat::Json;
    let stdout = if json {
        output::auto_reply_json(reply.kind.channel(), &reply.text)
    } else {
        output::auto_reply_output(&reply.text)
    };
    record_auto_reply(state, task, &reply, &request_id);
    log(&format!(
        "request {request_id} answered automatically ({})",
        reply.kind.channel()
    ));
    let _ = ipc::write_msg(
        w,
        &ServerMsg::Accepted {
            request_id: request_id.clone(),
        },
    )
    .await;
    let _ = ipc::write_msg(
        w,
        &ServerMsg::Final {
            stdout,
            exit_code: 0,
        },
    )
    .await;
    // The counters moved.
    broadcast_away(state);
}

/// Reply-history entry of an automatic reply: the Agent's question and the text it received,
/// recorded under the `away` / `mute` channel so the history can single them out.
fn record_auto_reply(
    state: &Arc<ServerState>,
    task: &TaskRequest,
    reply: &AutoReply,
    request_id: &str,
) {
    let config = state.config_snapshot();
    let limit = config.general.history_limit;
    if limit == 0 || !task.record_history {
        return;
    }
    let mut entry = auto_reply_history_entry(task, reply, request_id, crate::history::now_ms());
    entry.session_title = crate::history::snapshot_session_title(
        entry.agent_kind.as_deref(),
        entry.agent_session_id.as_deref(),
        &config.codex_desktop,
    );
    crate::history::record(entry, limit);
}

fn auto_reply_history_entry(
    task: &TaskRequest,
    reply: &AutoReply,
    request_id: &str,
    timestamp_ms: i64,
) -> crate::history::HistoryEntry {
    crate::history::HistoryEntry {
        winner_device: None,
        device_name: None,
        platform: None,
        id: request_id.to_string(),
        timestamp_ms,
        asked_at_ms: Some(timestamp_ms),
        project: task.project.clone(),
        source: task.source.clone(),
        agent_kind: task.agent_kind.clone(),
        agent_session_id: task.agent_session_id.clone(),
        session_title: None,
        mcp_instance_id: task.mcp_instance_id.clone(),
        channel: reply.kind.channel().to_string(),
        action: ChannelAction::Send,
        is_markdown: task.is_markdown,
        message: task.message.clone(),
        questions: task.questions.clone(),
        answers: vec![crate::history::HistoryAnswer {
            selected_options: Vec::new(),
            user_input: Some(reply.text.clone()),
            images: Vec::new(),
            files: Vec::new(),
        }],
        annotations: Vec::new(),
        attachment_annotations: Vec::new(),
        draft: None,
        r#async: task.r#async,
        note_id: task.note_id.clone(),
        away_report: false,
        note_reply: None,
        remote: None,
    }
}

/// Applies the directive that came with an accepted answer and appends its guidance to what the
/// Agent receives (spec N3). A directive without a real answer behind it is dropped.
pub(super) fn finish_with_directive(
    state: &Arc<ServerState>,
    entry: &request::RequestEntry,
    outcome: RenderOutcome,
) -> RenderOutcome {
    let Some(directive) = entry.take_directive() else {
        return outcome;
    };
    if !entry.coordinator.answered() {
        return outcome;
    }
    let request = entry.request();
    if let Some(op) = directive.to_op(entry.away_session_key.as_deref()) {
        apply_away_op(state, &op);
    }
    let lang = Lang::resolve(&entry.show.lang);
    let todo_offer = request
        .whats_next
        .then(|| crate::todos::offer(&entry.show.project, now_ms()));
    let text = directive.guidance(request.whats_next, todo_offer, lang);
    log(&format!(
        "request {} answered with a {:?} directive",
        entry.request_id, directive.kind
    ));
    let kind = match directive.kind {
        away::DirectiveKind::Away => "away",
        away::DirectiveKind::Mute => "mute",
    };
    RenderOutcome {
        stdout: output::append_status(
            &outcome.stdout,
            &text,
            request.output_format == crate::models::OutputFormat::Json,
            Some(kind),
        ),
        ..outcome
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::daemon::away::{AutoKind, Directive, DirectiveKind, Scope};

    fn task() -> TaskRequest {
        serde_json::from_value(serde_json::json!({
            "message": {"text": "hello"},
            "questions": [{"message": "Which one?", "predefinedOptions": []}],
            "isMarkdown": false,
            "source": "Claude Code",
            "lang": "en",
            "project": "/work/app",
            "agentKind": "claude",
            "agentSessionId": "abc"
        }))
        .unwrap()
    }

    #[test]
    fn an_automatic_reply_is_recorded_as_the_users_side_of_the_exchange() {
        let reply = AutoReply {
            kind: AutoKind::Away,
            text: "keep going".to_string(),
        };
        let entry = auto_reply_history_entry(&task(), &reply, "req-1", 42);
        assert_eq!(entry.id, "req-1");
        assert_eq!(entry.channel, "away");
        assert_eq!(entry.action, ChannelAction::Send);
        assert_eq!(entry.project, "/work/app");
        assert_eq!(entry.agent_session_id.as_deref(), Some("abc"));
        assert_eq!(entry.questions[0].message, "Which one?");
        assert_eq!(entry.answers[0].user_input.as_deref(), Some("keep going"));
        let mute = AutoReply {
            kind: AutoKind::Mute,
            text: "stop".to_string(),
        };
        assert_eq!(
            auto_reply_history_entry(&task(), &mute, "req-2", 1).channel,
            "mute"
        );
    }

    /// A task that never writes reply history (the tests must not touch the real one).
    fn quiet_task() -> TaskRequest {
        let mut task = task();
        task.record_history = false;
        task
    }

    fn answer(option: &str) -> ChannelResult {
        ChannelResult {
            action: ChannelAction::Send,
            answers: vec![crate::models::QuestionAnswer {
                selected_options: vec![option.to_string()],
                ..Default::default()
            }],
            source_channel_id: "popup".to_string(),
            annotations: Vec::new(),
            attachment_annotations: Vec::new(),
            interjections: Vec::new(),
        }
    }

    #[tokio::test]
    async fn agent_note_acknowledgement_applies_away_and_mute_to_its_session() {
        for kind in [DirectiveKind::Away, DirectiveKind::Mute] {
            let dir = tempfile::tempdir().unwrap();
            let state = test_state(dir.path());
            let mut task = quiet_task();
            task.r#async = true;
            task.native_request_id = Some("note/test".into());
            task.questions = vec![crate::models::Question::note_acknowledgement(Lang::En)];
            let (entry, mut rx) = state.registry.create(task, None);
            let directive = Directive {
                kind,
                scope: Scope::Session,
                note: None,
            };
            assert!(inbox::submit_ask_answer(
                &state,
                &entry,
                answer("Received"),
                Some(directive),
                false
            )
            .await
            .unwrap());
            finish_with_directive(&state, &entry, rx.recv().await.unwrap());
            assert!(entry.session_key.is_none());
            let effective = state.away.effective(Some("sid:abc"));
            match kind {
                DirectiveKind::Away => assert!(matches!(
                    effective,
                    away::Effective::Away {
                        scope: Scope::Session,
                        ..
                    }
                )),
                DirectiveKind::Mute => assert!(matches!(effective, away::Effective::Mute { .. })),
            }
            assert_eq!(
                state.away.effective(Some("sid:other")),
                away::Effective::Normal
            );
        }
    }

    #[cfg(unix)]
    #[test]
    fn agent_note_mute_history_is_excluded_from_show_last() {
        use crate::onboarding::testutil;
        if !testutil::in_child() {
            testutil::run_in_child(
                module_path!(),
                "agent_note_mute_history_is_excluded_from_show_last",
            );
            return;
        }
        let dir = tempfile::tempdir().unwrap();
        let state = test_state(dir.path());
        let mut note = task();
        note.r#async = true;
        let mute = AutoReply {
            kind: AutoKind::Mute,
            text: "stop".into(),
        };
        record_auto_reply(&state, &note, &mute, "muted-note");
        assert!(crate::history::entry_by_id("muted-note").unwrap().r#async);
        assert_eq!(
            crate::history::recent_sends_for_session("claude", "abc", 1).total,
            0
        );
        assert_eq!(
            crate::history::count_sends_for_session_after("claude", "abc", 0),
            0
        );
    }

    #[tokio::test]
    async fn an_accepted_answer_applies_its_directive_and_carries_the_guidance() {
        let dir = tempfile::tempdir().unwrap();
        let state = test_state(dir.path());
        let (entry, mut rx) = state.registry.create(quiet_task(), None);
        entry.set_directive(Some(Directive {
            kind: DirectiveKind::Mute,
            scope: Scope::Session,
            note: None,
        }));
        entry.coordinator.submit(answer("A"));
        let outcome = rx.recv().await.expect("a rendered result");
        let out = finish_with_directive(&state, &entry, outcome);
        // The user's answer first, then the guidance in its own status block.
        assert!(
            out.stdout.starts_with("[selected_options]\nA"),
            "{}",
            out.stdout
        );
        assert!(out.stdout.contains("\n\n[status]\n"), "{}", out.stdout);
        assert!(out.stdout.contains("turned AskHuman off"), "{}", out.stdout);
        // And the state really changed: the session is muted from now on.
        assert!(matches!(
            state.away.effective(Some("sid:abc")),
            away::Effective::Mute { .. }
        ));
        assert!(entry.take_directive().is_none(), "a directive applies once");
    }

    #[tokio::test]
    async fn an_away_directive_turns_global_away_on_with_its_note() {
        let dir = tempfile::tempdir().unwrap();
        let state = test_state(dir.path());
        let (entry, mut rx) = state.registry.create(quiet_task(), None);
        entry.set_directive(Some(Directive {
            kind: DirectiveKind::Away,
            scope: Scope::Global,
            note: Some("no prod".to_string()),
        }));
        entry.coordinator.submit(answer("A"));
        let outcome = rx.recv().await.expect("a rendered result");
        let out = finish_with_directive(&state, &entry, outcome);
        assert!(out.stdout.contains("--escalate"), "{}", out.stdout);
        assert!(out.stdout.contains("no prod"), "{}", out.stdout);
        let snapshot = away_snapshot(&state);
        assert_eq!(snapshot.global.unwrap().note.as_deref(), Some("no prod"));
    }

    #[tokio::test]
    async fn a_directive_without_a_real_answer_is_dropped() {
        let dir = tempfile::tempdir().unwrap();
        let state = test_state(dir.path());
        let (entry, mut rx) = state.registry.create(quiet_task(), None);
        entry.set_directive(Some(Directive {
            kind: DirectiveKind::Mute,
            scope: Scope::Session,
            note: None,
        }));
        entry.coordinator.submit(ChannelResult::cancel("popup"));
        let outcome = rx.recv().await.expect("a rendered result");
        let before = outcome.stdout.clone();
        let out = finish_with_directive(&state, &entry, outcome);
        assert_eq!(out.stdout, before);
        assert!(state.away.snapshot().sessions.is_empty());
    }

    #[tokio::test]
    async fn json_answers_get_the_guidance_in_status_and_name_the_directive() {
        let dir = tempfile::tempdir().unwrap();
        let state = test_state(dir.path());
        let mut task = quiet_task();
        task.output_format = crate::models::OutputFormat::Json;
        let (entry, mut rx) = state.registry.create(task, None);
        entry.set_directive(Some(Directive {
            kind: DirectiveKind::Mute,
            scope: Scope::Session,
            note: None,
        }));
        entry.coordinator.submit(answer("A"));
        let outcome = rx.recv().await.expect("a rendered result");
        let out = finish_with_directive(&state, &entry, outcome);
        let value: serde_json::Value = serde_json::from_str(&out.stdout).unwrap();
        assert_eq!(value["action"], "answer");
        assert_eq!(value["directive"], "mute");
        assert!(value["status"]
            .as_str()
            .unwrap()
            .contains("turned AskHuman off"));
    }

    #[test]
    fn a_mute_during_routing_stops_new_asks_and_native_cards_before_registration() {
        let dir = tempfile::tempdir().unwrap();
        let state = test_state(dir.path());
        let mut ask = task();
        assert_eq!(state.away.judge_task(&ask, 1), away::Verdict::Deliver);
        state.away.apply(&AwayOp::Start { note: None }, 2);
        assert!(mute_at_admission(&state, &ask).is_none());
        assert_eq!(state.away.snapshot().global.unwrap().replies, 0);
        state.away.apply(
            &AwayOp::AgentMute {
                agent: "claude".into(),
                muted: true,
            },
            3,
        );
        assert_eq!(
            mute_at_admission(&state, &ask).unwrap().kind,
            AutoKind::Mute
        );
        assert_eq!(state.away.snapshot().muted_agents[0].replies, 1);
        ask.stop_confirmation = true;
        assert_eq!(
            mute_at_admission(&state, &ask).unwrap().kind,
            AutoKind::Mute
        );
        ask.stop_confirmation = false;
        ask.native_request_id = Some(crate::agents::failure::card_id(
            AgentKind::Claude,
            "abc",
            "r1",
        ));
        assert_eq!(
            mute_at_admission(&state, &ask).unwrap().kind,
            AutoKind::Mute
        );
        ask.native_request_id = Some("note/update".into());
        ask.r#async = true;
        assert!(mute_at_admission(&state, &ask).is_none());
    }

    #[test]
    fn restoring_refuses_host_and_agent_mutes_before_pending_cards_are_visible() {
        let dir = tempfile::tempdir().unwrap();
        let mut state = test_state(dir.path());
        let runtime =
            live_update::Runtime::open_at(&dir.path().join("requests.sqlite3"), &state.registry)
                .unwrap();
        Arc::get_mut(&mut state).unwrap().recovery = Some(runtime);
        for op in [
            AwayOp::SetGlobal {
                mode: away::GlobalMode::Mute,
                note: None,
            },
            AwayOp::AgentMute {
                agent: "codex".into(),
                muted: true,
            },
        ] {
            let blocked = apply_away_op(&state, &op).blocked.unwrap();
            assert_eq!(blocked.reason.as_deref(), Some("restoring"));
            assert_eq!(blocked.count, 0);
            assert!(!state.away.snapshot().has_any_mute());
        }
        assert!(apply_away_op(&state, &AwayOp::EndMute { all_agents: true })
            .blocked
            .is_none());
    }

    #[tokio::test]
    async fn an_unbound_mcp_ask_is_judged_by_family_without_guessing_a_session() {
        let mut ask = task();
        ask.agent_kind = None;
        ask.agent_session_id = None;
        ask.from_mcp = true;
        ask.caller_pid = 0;
        assert!(
            resolve_unbound_caller(&mut ask, |_| panic!("rejected hint"))
                .await
                .is_none()
        );
        ask.caller_pid = 123;
        resolve_unbound_caller(&mut ask, |pid| {
            assert_eq!(pid, 123);
            Some((AgentKind::Codex, 456))
        })
        .await;
        assert_eq!(ask.agent_kind.as_deref(), Some("codex"));
        assert!(ask.agent_session_id.is_none());
        let engine = away::AwayEngine::in_memory();
        engine.apply(
            &AwayOp::AgentMute {
                agent: "codex".into(),
                muted: true,
            },
            1,
        );
        assert!(
            matches!(engine.judge_task(&ask, 2), away::Verdict::Reply(r) if r.kind == AutoKind::Mute)
        );
    }

    #[test]
    fn gateway_reads_the_cached_agents_and_a_local_refresh_honors_dev_isolation() {
        let _env = crate::development::testkit::process_env_lock();
        let dir = tempfile::tempdir().unwrap();
        let _target = crate::development::testkit::pin_project_dev_target(dir.path());
        let state = test_state(dir.path());
        assert!(configured_agents().is_empty());
        *state.configured_agents.lock().unwrap() = vec!["codex".into()];
        assert_eq!(away_snapshot_light(&state).configured_agents, ["codex"]);
        let (tx, mut frames) = tokio::sync::mpsc::unbounded_channel();
        state.agent_subs.lock().unwrap().push(tx);
        assert!(apply_away_op(&state, &AwayOp::State)
            .configured_agents
            .is_empty());
        assert!(away_snapshot_light(&state).configured_agents.is_empty());
        assert!(matches!(
            frames.try_recv(),
            Ok(ServerMsg::AgentsState { away: None, .. })
        ));
        apply_away_op(&state, &AwayOp::State);
        assert!(frames.try_recv().is_err());
    }

    #[test]
    fn mute_blocks_only_the_host_and_the_agent_waiting_for_an_answer() {
        let _env = crate::development::testkit::process_env_lock();
        let dir = tempfile::tempdir().unwrap();
        let _target = crate::development::testkit::pin_project_dev_target(dir.path());
        let state = test_state(dir.path());
        assert!(away_for_frame(&state).is_none());
        let mut ask = task();
        ask.agent_kind = Some("codex".into());
        let (entry, _rx) = state.registry.create(ask, None);
        let global = AwayOp::SetGlobal {
            mode: away::GlobalMode::Mute,
            note: None,
        };
        let agent = |name: &str, muted| AwayOp::AgentMute {
            agent: name.into(),
            muted,
        };
        let (tx, mut frames) = tokio::sync::mpsc::unbounded_channel();
        state.agent_subs.lock().unwrap().push(tx);

        for op in [&global, &agent("codex", true)] {
            let snapshot = apply_away_op(&state, op);
            let blocked = snapshot.blocked.unwrap();
            assert_eq!(blocked.count, 1);
            assert_eq!(blocked.agents, ["codex"]);
            assert_eq!(blocked.first_request_id.as_ref(), Some(&entry.request_id));
            assert!(!state.away.snapshot().has_any_mute());
            assert!(frames.try_recv().is_err());
        }
        let frame = away_for_frame(&state).unwrap();
        assert!(frame.blocked.is_none());
        assert!(frame.configured_agents.is_empty());
        assert!(!frame.any_away());
        assert!(crate::app::away_capsule::view_model(&frame, &[], &[]).is_none());
        assert!(
            matches!(build_tray_state(&state), ServerMsg::TrayState { away: Some(away), .. }
            if away.pending_blocks == frame.pending_blocks)
        );
        assert_eq!(frame.pending_blocks.unwrap().total, 1);
        let snapshot = apply_away_op(&state, &agent("antigravity", true));
        assert!(snapshot.blocked.is_none());
        assert!(snapshot.is_agent_muted("antigravity"));
        assert!(matches!(
            frames.try_recv(),
            Ok(ServerMsg::AgentsState { .. })
        ));
        let snapshot = apply_away_op(&state, &agent("antigravity", false));
        assert!(!snapshot.has_any_mute());
        for op in [
            AwayOp::Start { note: None },
            AwayOp::End,
            AwayOp::SetGlobal {
                mode: away::GlobalMode::Off,
                note: None,
            },
            AwayOp::Session {
                session_key: "sid:abc".into(),
                setting: away::SessionSetting::Mute,
                note: None,
            },
        ] {
            assert!(apply_away_op(&state, &op).blocked.is_none());
        }
        state.registry.remove(&entry.request_id);
        let snapshot = apply_away_op(&state, &global);
        assert!(snapshot.is_global_muted());
        assert!(snapshot.pending_blocks.is_none());
    }

    #[tokio::test]
    async fn local_target_reports_blocked_until_only_an_async_note_remains() {
        let dir = tempfile::tempdir().unwrap();
        let state = test_state(dir.path());
        let mut note = task();
        note.r#async = true;
        note.native_request_id = Some("note/update".into());
        let (_note, _note_rx) = state.registry.create(note, None);
        let (ask, _rx) = state.registry.create(task(), None);
        let op = AwayOp::AgentMute {
            agent: "claude".into(),
            muted: true,
        };
        let results = target_away(&state, ipc::AwayScope::Local, "one", op.clone()).await;
        assert!(matches!(&results["local"], ipc::AwayResult::Blocked(b) if b.count == 1));
        state.registry.remove(&ask.request_id);
        let results = target_away(&state, ipc::AwayScope::Local, "two", op).await;
        assert!(matches!(&results["local"], ipc::AwayResult::Applied(_)));
        assert!(state.away.snapshot().is_agent_muted("claude"));
        let snapshot = apply_away_op(
            &state,
            &AwayOp::SetGlobal {
                mode: away::GlobalMode::Mute,
                note: None,
            },
        );
        assert!(snapshot.is_global_muted());
    }

    #[test]
    fn escalated_questions_are_counted_while_they_wait() {
        let dir = tempfile::tempdir().unwrap();
        let state = test_state(dir.path());
        assert_eq!(away_snapshot(&state).escalated_waiting, 0);
        let (plain, _plain_rx) = state.registry.create(quiet_task(), None);
        let (escalated, _escalated_rx) = state.registry.create_escalated(
            quiet_task(),
            None,
            Some(crate::models::EscalationReason::Asked),
        );
        assert!(plain.request().escalated.is_none());
        assert_eq!(
            escalated.request().escalated,
            Some(crate::models::EscalationReason::Asked)
        );
        assert_eq!(away_snapshot(&state).escalated_waiting, 1);
        state.registry.remove(&escalated.request_id);
        assert_eq!(away_snapshot(&state).escalated_waiting, 0);
    }

    #[test]
    fn unmute_notices_follow_the_last_effective_layer_only() {
        let dir = tempfile::tempdir().unwrap();
        let state = test_state(dir.path());
        state.agents.apply_event(
            AgentKind::Claude,
            LifecycleEvent::TurnStart,
            "abc",
            None,
            None,
            0,
        );
        let agent = |muted| AwayOp::AgentMute {
            agent: "claude".into(),
            muted,
        };
        let session = |setting| AwayOp::Session {
            session_key: "sid:abc".into(),
            setting,
            note: None,
        };
        apply_away_op(&state, &agent(true));
        apply_away_op(&state, &session(away::SessionSetting::Mute));
        apply_away_op(&state, &session(away::SessionSetting::Follow));
        assert!(state.interject.queued_sessions().is_empty());
        apply_away_op(
            &state,
            &AwayOp::SetGlobal {
                mode: away::GlobalMode::Mute,
                note: None,
            },
        );
        apply_away_op(&state, &AwayOp::EndMute { all_agents: false });
        assert!(state.interject.queued_sessions().is_empty());
        apply_away_op(&state, &agent(false));
        assert_eq!(state.interject.queued_sessions(), ["abc"]);
        assert!(state.interject.pending_sessions().is_empty());
    }

    #[test]
    fn leaving_mute_queues_the_unmute_notice_for_a_registered_session_only() {
        let dir = tempfile::tempdir().unwrap();
        let state = test_state(dir.path());
        state.agents.apply_event(
            AgentKind::Claude,
            LifecycleEvent::TurnStart,
            "abc",
            None,
            None,
            0,
        );
        let mute = |key: &str, setting| AwayOp::Session {
            session_key: key.to_string(),
            setting,
            note: None,
        };
        apply_away_op(&state, &mute("sid:abc", away::SessionSetting::Mute));
        apply_away_op(&state, &mute("mcp:inst", away::SessionSetting::Mute));
        assert_eq!(state.interject.pending_count("abc"), 0);
        apply_away_op(&state, &mute("sid:abc", away::SessionSetting::Follow));
        apply_away_op(&state, &mute("mcp:inst", away::SessionSetting::Follow));
        assert_eq!(state.interject.full_text("abc"), "");
        assert!(state.interject.snapshot("abc").is_empty());
        assert!(matches!(
            state.interject.poll_for_stop("abc"),
            crate::agents::interject::PollOutcome::None
        ));
        assert!(state.interject.pending_sessions().is_empty());
        assert_eq!(state.interject.queued_sessions(), vec!["abc".to_string()]);
    }

    #[test]
    fn the_trays_ask_me_now_interjection_arms_one_delivered_question() {
        let dir = tempfile::tempdir().unwrap();
        let state = test_state(dir.path());
        apply_away_op(&state, &AwayOp::Start { note: None });
        // Any other interjection leaves the session intercepted.
        note_requested_ask(&state, "abc", "please check the logs");
        assert!(matches!(
            state.away.judge_task(&task(), 10),
            away::Verdict::Reply(_)
        ));
        note_requested_ask(&state, "abc", away::QUICK_ASK_TEXT);
        assert_eq!(
            state.away.judge_task(&task(), 20),
            away::Verdict::Escalated(crate::models::EscalationReason::Requested)
        );
        assert!(matches!(
            state.away.judge_task(&task(), 30),
            away::Verdict::Reply(_)
        ));
    }

    #[test]
    fn a_session_end_clears_its_override() {
        let dir = tempfile::tempdir().unwrap();
        let state = test_state(dir.path());
        apply_away_op(
            &state,
            &AwayOp::Session {
                session_key: "sid:abc".to_string(),
                setting: away::SessionSetting::Mute,
                note: None,
            },
        );
        session_ended(&state, "abc");
        assert!(state.away.snapshot().sessions.is_empty());
    }

    #[test]
    fn directives_map_to_the_operation_that_makes_them_true() {
        let away_all = Directive {
            kind: DirectiveKind::Away,
            scope: Scope::Global,
            note: Some(" careful ".to_string()),
        };
        assert_eq!(
            away_all.to_op(Some("sid:a")),
            Some(AwayOp::Start {
                note: Some("careful".to_string())
            })
        );
        let away_here = Directive {
            kind: DirectiveKind::Away,
            scope: Scope::Session,
            note: None,
        };
        assert_eq!(
            away_here.to_op(Some("sid:a")),
            Some(AwayOp::Session {
                session_key: "sid:a".to_string(),
                setting: away::SessionSetting::Away,
                note: None
            })
        );
        // Without a session key a session-scoped away falls back to the global switch (spec N5).
        assert_eq!(away_here.to_op(None), Some(AwayOp::Start { note: None }));
        let mute = Directive {
            kind: DirectiveKind::Mute,
            scope: Scope::Global,
            note: Some("ignored".to_string()),
        };
        assert_eq!(
            mute.to_op(Some("sid:a")),
            Some(AwayOp::Session {
                session_key: "sid:a".to_string(),
                setting: away::SessionSetting::Mute,
                note: None
            })
        );
        assert_eq!(mute.to_op(None), None);
    }

    #[test]
    fn directive_guidance_follows_the_kind_of_question_and_carries_the_note() {
        let away_dir = Directive {
            kind: DirectiveKind::Away,
            scope: Scope::Global,
            note: Some("no prod".to_string()),
        };
        let ask = away_dir.guidance(false, None, Lang::En);
        assert!(ask.contains("--escalate") && ask.contains("no prod"));
        let next = away_dir.guidance(true, None, Lang::En);
        assert!(next.contains("cannot give the next task right now"));
        assert!(next.contains("MCP: escalate: \"reason\"") && next.contains("no prod"));
        let mute = Directive {
            kind: DirectiveKind::Mute,
            scope: Scope::Session,
            note: None,
        };
        assert!(mute
            .guidance(false, None, Lang::Zh)
            .contains("关闭 AskHuman"));
    }

    #[test]
    fn a_directive_answered_at_a_task_boundary_names_the_claimable_todos_before_the_note() {
        let away_dir = Directive {
            kind: DirectiveKind::Away,
            scope: Scope::Global,
            note: Some("no prod".to_string()),
        };
        let offer = Some(crate::todos::Offer { claimable: 2 });
        let next = away_dir.guidance(true, offer, Lang::En);
        assert!(
            next.contains("This project has todos you can claim."),
            "{next}"
        );
        assert!(next.find("`todo claim`").unwrap() < next.find("no prod").unwrap());
        // A question in the middle of a task says nothing about the queue.
        let ask = away_dir.guidance(false, offer, Lang::En);
        assert!(!ask.contains("`todo claim`"), "{ask}");
        // Muting is not about work.
        let mute = Directive {
            kind: DirectiveKind::Mute,
            scope: Scope::Session,
            note: None,
        };
        assert!(!mute
            .guidance(true, offer, Lang::En)
            .contains("`todo claim`"));
    }
}
