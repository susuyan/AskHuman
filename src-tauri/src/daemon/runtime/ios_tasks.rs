//! New Agent tasks from the iOS app (docs/plans/ios-channel.md §4.7): what the phone may choose
//! from, and starting the Agent through the same launcher IM `/new` uses.

use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::sync::OnceLock;
use std::time::Duration;

use sha2::{Digest, Sha256};

use super::ios_agents::agent_key;
use super::task_launch::{
    resolve_task_body, start_task, task_gate_now, StartError, Started, TaskBlock, TaskSpec,
};
use super::*;
use crate::agents::model_catalog::cache::{CatalogCache, Peek, CATALOG_TTL, FAILURE_RETRY};
use crate::agents::model_catalog::source::{self, CatalogSource};
use crate::agents::model_catalog::{resolve_choice, AgentCatalog, ModelChoice};
use crate::agents::session_marks;
use crate::agents::skill_catalog;
use crate::codex_desktop::{self, LaunchTarget};
use crate::config::AgentTaskPermission;
use crate::integrations::agent_launch::{self, AgentReadiness, LaunchPermission, LaunchRecord};
use crate::integrations::agent_start::{self, LaunchStatuses};
use crate::ios::gateway::{
    HostBrowseEntry, TaskChoices, TaskLaunch, TaskSkillsReply, TaskWorkspaceAddOutcome,
    TaskWorkspaceBrowseOutcome, TaskWorkspaceEditOutcome, TodoChoices,
};
use crate::ios::wire::{
    self, AgentOption, DefaultModel, ModelOption, TaskOptions, TaskWorkspaceAdd,
    TaskWorkspaceAddResult, TaskWorkspaceEdit, TaskWorkspaceEditOp, TaskWorkspaceEditResult,
    TodoOption, WorkspaceOption,
};

/// Longest todo text sent to the phone; the full text stays on the Mac and is resolved by id.
const TODO_PREVIEW_CHARS: usize = 600;
/// Leave room for the message wrapper below the 512 KiB plaintext limit.
const TODO_OPTIONS_BYTES_BUDGET: usize = 480 * 1024;
/// Longest readiness reason sent to the phone.
const REASON_MAX_CHARS: usize = 160;
/// The phone's maximum wait for skill discovery. A late load can still fill the shared cache.
const SKILLS_CATALOG_WAIT: Duration = Duration::from_secs(4);
/// How long `task.options` waits for an Agent's model list the first time it is asked for. A
/// list that is later than this fills the cache for the next ask; the phone shows "Default" only
/// until then.
const OPTIONS_CATALOG_WAIT: Duration = Duration::from_secs(4);
const REFRESH_CATALOG_WAIT: Duration = Duration::from_secs(20);
/// How long `task.create` waits for a fresh model list when the cached one does not contain what
/// the phone picked.
const CREATE_CATALOG_WAIT: Duration = Duration::from_secs(6);
/// The most bytes of model lists in one `task.options`, all Agents together. Real lists are far
/// smaller; this keeps a pathological one from pushing the message past the wire's size limit.
const MODELS_BYTES_BUDGET: usize = 240 * 1024;

fn block_reason(block: TaskBlock) -> &'static str {
    match block {
        TaskBlock::Disabled => "disabled",
        TaskBlock::NotReady => "notReady",
        TaskBlock::NoTerminal => "noTerminal",
    }
}

fn permission_mode(config: &AppConfig) -> &'static str {
    match config.agent_tasks.permission_prompt {
        AgentTaskPermission::Ask => "ask",
        AgentTaskPermission::AgentDefault => "agentDefault",
        AgentTaskPermission::Yolo => "yolo",
    }
}

/// Stable id of a workspace on the wire: the phone never sees (or sends) a path.
fn workspace_id(path: &str) -> String {
    #[cfg(windows)]
    let path = crate::path_identity::key(path);
    Sha256::digest(path.as_bytes())
        .iter()
        .take(8)
        .map(|byte| format!("{byte:02x}"))
        .collect()
}

fn clip(text: &str, max: usize) -> String {
    let text = text.trim();
    if text.chars().count() <= max {
        return text.to_string();
    }
    let mut out: String = text.chars().take(max.saturating_sub(1)).collect();
    out.push('…');
    out
}

/// `~/code/app` for a workspace inside the home directory.
fn parent_label(path: &str, home: &Path) -> String {
    #[cfg(windows)]
    let path = &crate::path_identity::windows_path(path);
    let Some(parent) = Path::new(path).parent() else {
        return String::new();
    };
    match parent.strip_prefix(home) {
        Ok(rest) if rest.as_os_str().is_empty() => "~".into(),
        Ok(rest) => format!("~/{}", rest.display()),
        Err(_) => parent.display().to_string(),
    }
}

/// What the probes of the installed Agents found.
struct AgentProbes {
    readiness: Vec<AgentReadiness>,
    /// Where a task started now would run, for the families with a route besides the CLI: Codex's
    /// App, Cursor's Agents window, Antigravity's App and a connected DeepSeek Harness.
    statuses: LaunchStatuses,
}

fn probe_agents() -> AgentProbes {
    // Families that cannot launch at all never appear on the phone, not even as a card that
    // stays "not ready" with a reason the user cannot act on.
    let readiness = agent_launch::launchable_readiness();
    let statuses = LaunchStatuses::read();
    AgentProbes {
        readiness,
        statuses,
    }
}

/// Only ask for catalogs along routes that can start a task.
fn catalog_routes(probes: &AgentProbes) -> Vec<(AgentKind, LaunchTarget)> {
    probes
        .readiness
        .iter()
        .filter_map(|item| Some((item.kind, agent_start::route(item, &probes.statuses)?)))
        .collect()
}

fn catalog_cache() -> &'static Arc<CatalogCache> {
    static CACHE: OnceLock<Arc<CatalogCache>> = OnceLock::new();
    CACHE.get_or_init(|| CatalogCache::new(CATALOG_TTL, FAILURE_RETRY))
}

/// The cached model lists of `routes`, each Agent asked at the same time. An Agent whose list is
/// not there in time (or never will be) is missing from the result.
async fn fetch_catalogs(
    routes: Vec<(AgentKind, LaunchTarget)>,
    request: &wire::TaskOptionsGet,
) -> HashMap<AgentKind, Arc<AgentCatalog>> {
    fetch_catalogs_with(
        routes,
        request,
        catalog_cache(),
        source::for_route,
        source::load_timeout,
    )
    .await
}

async fn fetch_catalogs_with(
    routes: Vec<(AgentKind, LaunchTarget)>,
    request: &wire::TaskOptionsGet,
    cache: &Arc<CatalogCache>,
    lookup: fn(AgentKind, LaunchTarget) -> Option<CatalogSource>,
    reload: fn(&CatalogSource, Duration) -> Result<AgentCatalog, String>,
) -> HashMap<AgentKind, Arc<AgentCatalog>> {
    let force_reload = request.force_reload == Some(true);
    let requested_kind = request.agent_kind.as_deref().and_then(AgentKind::parse);
    let fetched =
        futures_util::future::join_all(routes.into_iter().map(|(kind, target)| async move {
            // With a custom launch, the native CLI lookup can still be cold. It shares
            // the phone's catalog budget with the model listing.
            let force_this =
                force_reload && (request.agent_kind.is_none() || requested_kind == Some(kind));
            let wait = if force_this {
                REFRESH_CATALOG_WAIT
            } else {
                OPTIONS_CATALOG_WAIT
            };
            let deadline = tokio::time::Instant::now() + wait;
            let lookup = tokio::task::spawn_blocking(move || lookup(kind, target));
            let Ok(Ok(Some(source))) = tokio::time::timeout_at(deadline, lookup).await else {
                return (kind, None);
            };
            let key = source.cache_key();
            let loader = source.clone();
            let remaining = deadline.saturating_duration_since(tokio::time::Instant::now());
            let catalog = if force_this {
                cache
                    .force_refresh(&key, remaining, move || {
                        reload(&loader, source::REFRESH_LISTING_TIMEOUT)
                    })
                    .await
            } else if force_reload && request.agent_kind.is_some() {
                match cache.peek(&key) {
                    Peek::Fresh(catalog) | Peek::Stale(catalog) => Some(catalog),
                    Peek::Missing => None,
                }
            } else {
                cache
                    .get(&key, remaining, move || {
                        reload(&loader, source::LISTING_TIMEOUT)
                    })
                    .await
            }
            // The list may be half an hour old; what "Default" means is read from the
            // configuration as it is now.
            .map(|catalog| Arc::new(source::refresh_default(&source, &catalog)));
            (kind, catalog)
        }))
        .await;
    fetched
        .into_iter()
        .filter_map(|(kind, catalog)| Some((kind, catalog?)))
        .collect()
}

/// What the phone is shown of an Agent's catalog: the models (until `budget` bytes are used up)
/// and what "Default" stands for. Nothing known gives nothing, and the phone offers "Default" only.
fn model_options(
    catalog: Option<&AgentCatalog>,
    budget: &mut usize,
) -> (Option<Vec<ModelOption>>, Option<DefaultModel>) {
    let Some(catalog) = catalog else {
        return (None, None);
    };
    let mut models = Vec::new();
    for entry in &catalog.models {
        let option = ModelOption {
            fast_supported: catalog
                .speed
                .as_ref()
                .map(|speed| speed.fast_models.contains(&entry.id)),
            // Filled in afterwards for the one Agent that has a Max mode.
            max_required: None,
            id: entry.id.clone(),
            label: entry.label.clone(),
            note: entry.note.clone(),
            efforts: (!entry.efforts.is_empty()).then(|| entry.efforts.clone()),
            default_effort: entry.default_effort.clone(),
        };
        let size = serde_json::to_vec(&option).map_or(usize::MAX, |bytes| bytes.len());
        if size > *budget {
            break;
        }
        *budget -= size;
        models.push(option);
    }
    let default = &catalog.default;
    let default_model = (default.label.is_some() || !default.efforts.is_empty()).then(|| {
        DefaultModel {
            // The global default is not proof of a workspace's effective model.
            fast_supported: None,
            max_required: None,
            label: default.label.clone(),
            efforts: (!default.efforts.is_empty()).then(|| default.efforts.clone()),
            // A default effort that is not one of the offered ones would mark nothing.
            default_effort: default
                .default_effort
                .clone()
                .filter(|effort| default.efforts.contains(effort)),
        }
    });
    ((!models.is_empty()).then_some(models), default_model)
}

/// The Agents of `task.options`: readiness, why not, and the models of the ones that can start.
fn agent_options(
    probes: &AgentProbes,
    mode: &str,
    lang: Lang,
    catalogs: &HashMap<AgentKind, Arc<AgentCatalog>>,
) -> Vec<AgentOption> {
    let mut budget = MODELS_BYTES_BUDGET;
    probes
        .readiness
        .iter()
        .map(|item| {
            let is_codex = item.kind == AgentKind::Codex;
            let is_antigravity = item.kind == AgentKind::Antigravity;
            // Cursor says so only when its Agents window is involved; the terminal route keeps
            // the words it always had.
            let cursor_desktop = item.kind == AgentKind::Cursor
                && (probes.statuses.cursor.target == Some(LaunchTarget::Desktop)
                    || probes.statuses.cursor.preference == LaunchTarget::Desktop);
            let route = agent_start::route(item, &probes.statuses);
            let ready = route.is_some();
            let subtitle = if is_codex {
                probes.statuses.codex.description(lang)
            } else if is_antigravity {
                probes.statuses.antigravity.description(lang)
            } else if item.kind == AgentKind::Dsh {
                probes.statuses.dsh.description(lang)
            } else if cursor_desktop {
                probes.statuses.cursor.description(lang)
            } else {
                item.integration_mode.clone()
            };
            let reason = (!ready).then(|| {
                // These have a route besides the CLI, so "not ready" is explained by their
                // routes, not by the CLI's diagnostics alone.
                let reason = if is_codex {
                    probes.statuses.codex.description(lang)
                } else if is_antigravity {
                    probes.statuses.antigravity.description(lang)
                } else if item.kind == AgentKind::Dsh {
                    probes.statuses.dsh.description(lang)
                } else if item.kind == AgentKind::Cursor {
                    probes.statuses.cursor.description(lang)
                } else {
                    item.diagnostics.first().cloned().unwrap_or_default()
                };
                clip(&reason, REASON_MAX_CHARS)
            });
            let (models, default_model) = if ready {
                let catalog = catalogs.get(&item.kind).map(|catalog| &**catalog);
                model_options(catalog, &mut budget)
            } else {
                (None, None)
            };
            AgentOption {
                max_control: None,
                speed_control: (is_codex
                    && ready
                    && catalogs.get(&item.kind).is_some_and(|c| c.speed.is_some()))
                .then_some(true),
                kind: item.kind.as_str().to_string(),
                label: item.label.clone(),
                ready,
                subtitle,
                // Pi has no permission step; otherwise the Mac decides whether the user is asked.
                permission_selectable: agent_launch::permission_choice(item.kind) && mode == "ask",
                reason: reason.filter(|reason| !reason.is_empty()),
                models,
                default_model,
                // The Mac finds a session again by the id of its launch, which only a terminal task has.
                mark_preset: (route == Some(LaunchTarget::Terminal)).then_some(true),
            }
        })
        .collect()
}

/// Adds what Cursor's Max mode means to the Cursor agent of `task.options` (docs/specs/cursor-max-control.md
/// §5): the switch is offered, and each model says whether it can run without Max. With no hints
/// (the token-based plan, or the "follow Cursor" policy) the options stay exactly as they were.
fn apply_max_hints(
    agents: &mut [AgentOption],
    hints: Option<&crate::agents::cursor_max::Hints>,
    target: crate::agents::cursor_max::Target,
) {
    let Some(hints) = hints else {
        return;
    };
    for agent in agents
        .iter_mut()
        .filter(|agent| agent.kind == AgentKind::Cursor.as_str() && agent.ready)
    {
        agent.max_control = Some(true);
        for model in agent.models.iter_mut().flatten() {
            model.max_required = hints.need(&model.id).as_bool();
        }
        // What "Default" stands for depends on where the task runs.
        let default = hints.default_model(target).need.as_bool();
        if default.is_some() {
            agent
                .default_model
                .get_or_insert_with(DefaultModel::default)
                .max_required = default;
        }
    }
}

/// What a phone may pick from. Mirrors the gates of IM `/new`, but reports them as codes.
pub(super) async fn choices(state: &Arc<ServerState>) -> TaskChoices {
    choices_with(state, wire::TaskOptionsGet::default()).await
}

pub(super) async fn choices_with(
    state: &Arc<ServerState>,
    request: wire::TaskOptionsGet,
) -> TaskChoices {
    let config = state.config_snapshot();
    let mode = permission_mode(&config);
    if let Err(block) = task_gate_now(&config).await {
        return TaskChoices::blocked(mode, block_reason(block));
    }
    // The workspace scan and the Agent probes (login-shell lookups that can take seconds on a slow
    // shell) are independent; run side by side so the phone's 15 s wait is spent once, not twice.
    let (workspaces, probes) = tokio::join!(
        tokio::task::spawn_blocking(crate::agents::workspaces::refresh_all),
        tokio::task::spawn_blocking(probe_agents),
    );
    let all_workspaces = workspaces.unwrap_or_default();
    let probes = probes.unwrap_or_else(|_| AgentProbes {
        readiness: Vec::new(),
        statuses: LaunchStatuses::read(),
    });
    let browse_supported = has_valid_browse_roots(&config).then_some(true);
    let (visible_workspaces, visible_ids, hidden_workspaces, hidden_ids) =
        split_workspace_options(all_workspaces);
    let hidden_opt = (!hidden_workspaces.is_empty()).then_some(hidden_workspaces);
    if visible_workspaces.is_empty() {
        let mut blocked = TaskChoices::blocked(mode, "noWorkspace");
        blocked.options.hidden_workspaces = hidden_opt;
        blocked.options.browse_supported = browse_supported;
        blocked.hidden_workspaces = hidden_ids;
        return blocked;
    }
    // Only Agents that can be started get a model list; the lists come from the cache and are
    // asked for side by side, so the wait is spent once whatever the number of Agents.
    let catalogs = fetch_catalogs(catalog_routes(&probes), &request).await;
    let mut agents = agent_options(&probes, mode, Lang::current(), &catalogs);
    if agents
        .iter()
        .any(|agent| agent.kind == AgentKind::Cursor.as_str() && agent.ready)
    {
        // Cursor's own files and the settings, read now: nothing about Max is cached here.
        let hints = tokio::task::spawn_blocking(crate::agents::cursor_max::Hints::load)
            .await
            .ok()
            .flatten();
        apply_max_hints(
            &mut agents,
            hints.as_ref(),
            if probes.statuses.cursor.target == Some(LaunchTarget::Desktop) {
                crate::agents::cursor_max::Target::Desktop
            } else {
                crate::agents::cursor_max::Target::Cli
            },
        );
    }
    if !agents.iter().any(|agent| agent.ready) {
        let mut blocked = TaskChoices::blocked(mode, "noAgent");
        blocked.options.hidden_workspaces = hidden_opt;
        blocked.options.browse_supported = browse_supported;
        blocked.hidden_workspaces = hidden_ids;
        return blocked;
    }
    TaskChoices {
        options: TaskOptions {
            req_id: None,
            attachments_supported: Some(true),
            enabled: true,
            blocked: None,
            permission_mode: mode.to_string(),
            workspaces: visible_workspaces,
            hidden_workspaces: hidden_opt,
            agents,
            browse_supported,
        },
        workspaces: visible_ids,
        hidden_workspaces: hidden_ids,
    }
}

type SplitWorkspaceOptions = (
    Vec<WorkspaceOption>,
    HashMap<String, String>,
    Vec<WorkspaceOption>,
    HashMap<String, String>,
);

fn split_workspace_options(
    items: Vec<crate::agents::workspaces::Workspace>,
) -> SplitWorkspaceOptions {
    let mut visible = Vec::new();
    let mut visible_ids = HashMap::new();
    let mut hidden = Vec::new();
    let mut hidden_ids = HashMap::new();
    for workspace in items {
        let id = workspace_id(&workspace.path);
        let option = WorkspaceOption {
            id: id.clone(),
            subtitle: parent_label(&workspace.path, &crate::paths::home()),
            label: workspace.label,
            pinned: workspace.pinned,
            last_used_at: workspace.last_used_at as i64 * 1000,
        };
        if workspace.hidden {
            hidden_ids.insert(id, workspace.path);
            hidden.push(option);
        } else {
            visible_ids.insert(id, workspace.path);
            visible.push(option);
        }
    }
    (visible, visible_ids, hidden, hidden_ids)
}

/// Applies one remote workspace management action (pin/unpin/hide/unhide/forget) on this Mac.
pub(super) async fn edit_workspace(
    path: &str,
    edit: &TaskWorkspaceEdit,
) -> TaskWorkspaceEditOutcome {
    let config = AppConfig::load_without_secrets();
    if !config.agent_tasks.enabled {
        return TaskWorkspaceEditOutcome::refused(edit, "disabled");
    }
    let path_owned = path.to_string();
    let edit_owned = edit.clone();
    tokio::task::spawn_blocking(move || {
        let res = match edit_owned.op {
            TaskWorkspaceEditOp::Pin => crate::agents::workspaces::set_pinned(&path_owned, true),
            TaskWorkspaceEditOp::Unpin => crate::agents::workspaces::set_pinned(&path_owned, false),
            TaskWorkspaceEditOp::Hide => crate::agents::workspaces::set_hidden(&path_owned, true),
            TaskWorkspaceEditOp::Unhide => {
                crate::agents::workspaces::set_hidden(&path_owned, false)
            }
            TaskWorkspaceEditOp::Forget => crate::agents::workspaces::forget(&path_owned),
        };
        if let Err(err) = res {
            let code = if err.contains("not found") {
                "notFound"
            } else {
                "failed"
            };
            return TaskWorkspaceEditOutcome::refused(&edit_owned, code);
        }
        let existing: Vec<_> = crate::agents::workspaces::list()
            .into_iter()
            .filter(|w| Path::new(&w.path).is_dir())
            .collect();
        let (visible, visible_ids, hidden, hidden_ids) = split_workspace_options(existing);
        TaskWorkspaceEditOutcome {
            result: TaskWorkspaceEditResult {
                client_msg_id: edit_owned.client_msg_id,
                workspace_id: edit_owned.workspace_id,
                op: edit_owned.op,
                ok: true,
                error: None,
                workspaces: Some(visible),
                hidden_workspaces: (!hidden.is_empty()).then_some(hidden),
            },
            workspaces: visible_ids,
            hidden_workspaces: hidden_ids,
        }
    })
    .await
    .unwrap_or_else(|_| TaskWorkspaceEditOutcome::refused(edit, "failed"))
}

const MAX_BROWSE_ENTRIES: usize = 100;
const MAX_BROWSE_DEPTH: usize = 12;

fn is_skipped_browse_name(name: &str) -> bool {
    if name.is_empty() || name.starts_with('.') {
        return true;
    }
    matches!(
        name,
        "node_modules"
            | "target"
            | "build"
            | "dist"
            | "DerivedData"
            | "__pycache__"
            | "Pods"
            | "vendor"
    )
}

fn dir_label(path: &Path) -> String {
    path.file_name()
        .and_then(|v| v.to_str())
        .filter(|v| !v.is_empty())
        .map(str::to_string)
        .unwrap_or_else(|| path.to_string_lossy().to_string())
}

fn canonical_browse_roots(raw_roots: &[String]) -> Vec<PathBuf> {
    let mut seen = std::collections::HashSet::new();
    let mut roots = Vec::new();
    for raw in raw_roots {
        let trimmed = raw.trim();
        if trimmed.is_empty() {
            continue;
        }
        let Ok(canonical) = std::fs::canonicalize(trimmed) else {
            continue;
        };
        // Never allow the filesystem root (e.g. `/` or `C:\`) to be exposed remotely.
        if !canonical.is_dir() || canonical.parent().is_none() {
            continue;
        }
        let key = crate::path_identity::key(&canonical.to_string_lossy());
        if seen.insert(key) {
            roots.push(canonical);
        }
    }
    roots
}

fn has_valid_browse_roots(config: &AppConfig) -> bool {
    config.agent_tasks.enabled
        && config.agent_tasks.remote_browse_enabled
        && !canonical_browse_roots(&config.agent_tasks.remote_browse_roots).is_empty()
}

fn matching_browse_root<'a>(canonical: &Path, roots: &'a [PathBuf]) -> Option<&'a PathBuf> {
    roots.iter().find(|root| canonical.starts_with(root))
}

fn has_browsable_children(dir: &Path, root: &Path) -> bool {
    let Ok(entries) = std::fs::read_dir(dir) else {
        return false;
    };
    for entry in entries.flatten().take(64) {
        let name = entry.file_name().to_string_lossy().to_string();
        if is_skipped_browse_name(&name) {
            continue;
        }
        if let Ok(canonical) = std::fs::canonicalize(entry.path()) {
            if canonical.is_dir() && canonical.starts_with(root) {
                return true;
            }
        }
    }
    false
}

fn is_git_repo_dir(dir: &Path) -> bool {
    dir.join(".git").exists()
}

fn browse_workspaces_with(
    enabled: bool,
    raw_roots: &[String],
    known_visible_keys: &std::collections::HashSet<String>,
    dir_path: Option<&str>,
    query: Option<&str>,
) -> TaskWorkspaceBrowseOutcome {
    if !enabled {
        return TaskWorkspaceBrowseOutcome::failed("disabled");
    }
    let roots = canonical_browse_roots(raw_roots);
    if roots.is_empty() {
        return TaskWorkspaceBrowseOutcome::failed("disabled");
    }
    let needle = query.unwrap_or("").trim().to_lowercase();
    let matches_query = |label: &str| needle.is_empty() || label.to_lowercase().contains(&needle);

    let Some(raw_dir) = dir_path else {
        let mut entries: Vec<HostBrowseEntry> = roots
            .iter()
            .filter_map(|root| {
                let label = dir_label(root);
                if !matches_query(&label) {
                    return None;
                }
                let path_str = root.to_string_lossy().to_string();
                let key = crate::path_identity::key(&path_str);
                Some(HostBrowseEntry {
                    path: path_str,
                    label,
                    has_children: has_browsable_children(root, root),
                    is_git_repo: is_git_repo_dir(root),
                    already_added: known_visible_keys.contains(&key),
                })
            })
            .collect();
        entries.sort_by_key(|a| a.label.to_lowercase());
        let truncated = entries.len() > MAX_BROWSE_ENTRIES;
        entries.truncate(MAX_BROWSE_ENTRIES);
        return TaskWorkspaceBrowseOutcome {
            status: "ok".to_string(),
            current_path: None,
            current_already_added: None,
            parent_path: None,
            breadcrumb: Vec::new(),
            entries,
            truncated,
        };
    };

    let Ok(canonical_dir) = std::fs::canonicalize(raw_dir) else {
        return TaskWorkspaceBrowseOutcome::failed("denied");
    };
    if !canonical_dir.is_dir() {
        return TaskWorkspaceBrowseOutcome::failed("denied");
    }
    let Some(root) = matching_browse_root(&canonical_dir, &roots) else {
        return TaskWorkspaceBrowseOutcome::failed("denied");
    };
    let rel = canonical_dir.strip_prefix(root).unwrap_or(Path::new(""));
    let depth = rel.components().count();
    if depth > MAX_BROWSE_DEPTH {
        return TaskWorkspaceBrowseOutcome::failed("denied");
    }
    let mut breadcrumb = vec![dir_label(root)];
    for comp in rel.components() {
        breadcrumb.push(comp.as_os_str().to_string_lossy().to_string());
    }
    let parent_path = if depth == 0 {
        None
    } else {
        canonical_dir
            .parent()
            .filter(|p| p.starts_with(root))
            .map(|p| p.to_string_lossy().to_string())
    };
    let current_path_str = canonical_dir.to_string_lossy().to_string();
    let current_key = crate::path_identity::key(&current_path_str);

    let Ok(read_dir) = std::fs::read_dir(&canonical_dir) else {
        return TaskWorkspaceBrowseOutcome::failed("denied");
    };
    let mut entries = Vec::new();
    let mut seen_children = std::collections::HashSet::new();
    for item in read_dir.flatten() {
        let name = item.file_name().to_string_lossy().to_string();
        if is_skipped_browse_name(&name) || !matches_query(&name) {
            continue;
        }
        let Ok(child_canonical) = std::fs::canonicalize(item.path()) else {
            continue;
        };
        if !child_canonical.is_dir() || !child_canonical.starts_with(root) {
            continue;
        }
        let child_str = child_canonical.to_string_lossy().to_string();
        let child_key = crate::path_identity::key(&child_str);
        if !seen_children.insert(child_key.clone()) {
            continue;
        }
        let child_has_children =
            depth + 1 < MAX_BROWSE_DEPTH && has_browsable_children(&child_canonical, root);
        entries.push(HostBrowseEntry {
            path: child_str,
            label: name,
            has_children: child_has_children,
            is_git_repo: is_git_repo_dir(&child_canonical),
            already_added: known_visible_keys.contains(&child_key),
        });
    }
    entries.sort_by_key(|a| a.label.to_lowercase());
    let truncated = entries.len() > MAX_BROWSE_ENTRIES;
    entries.truncate(MAX_BROWSE_ENTRIES);
    TaskWorkspaceBrowseOutcome {
        status: "ok".to_string(),
        current_path: Some(current_path_str),
        current_already_added: Some(known_visible_keys.contains(&current_key)),
        parent_path,
        breadcrumb,
        entries,
        truncated,
    }
}

pub(super) async fn browse_workspaces(
    dir_path: Option<&str>,
    query: Option<&str>,
) -> TaskWorkspaceBrowseOutcome {
    let config = AppConfig::load_without_secrets();
    let enabled = config.agent_tasks.enabled && config.agent_tasks.remote_browse_enabled;
    let roots = config.agent_tasks.remote_browse_roots;
    let dir_owned = dir_path.map(str::to_string);
    let query_owned = query.map(str::to_string);
    tokio::task::spawn_blocking(move || {
        let known: std::collections::HashSet<String> = crate::agents::workspaces::list()
            .into_iter()
            .filter(|w| !w.hidden)
            .map(|w| crate::path_identity::key(&w.path))
            .collect();
        browse_workspaces_with(
            enabled,
            &roots,
            &known,
            dir_owned.as_deref(),
            query_owned.as_deref(),
        )
    })
    .await
    .unwrap_or_else(|_| TaskWorkspaceBrowseOutcome::failed("failed"))
}

pub(super) async fn add_workspace(path: &str, add: &TaskWorkspaceAdd) -> TaskWorkspaceAddOutcome {
    let config = AppConfig::load_without_secrets();
    if !config.agent_tasks.enabled || !config.agent_tasks.remote_browse_enabled {
        return TaskWorkspaceAddOutcome::refused(add, "disabled");
    }
    let roots = config.agent_tasks.remote_browse_roots;
    let path_owned = path.to_string();
    let add_owned = add.clone();
    tokio::task::spawn_blocking(move || {
        let valid_roots = canonical_browse_roots(&roots);
        if valid_roots.is_empty() {
            return TaskWorkspaceAddOutcome::refused(&add_owned, "disabled");
        }
        let Ok(canonical) = std::fs::canonicalize(&path_owned) else {
            return TaskWorkspaceAddOutcome::refused(&add_owned, "denied");
        };
        if !canonical.is_dir() || matching_browse_root(&canonical, &valid_roots).is_none() {
            return TaskWorkspaceAddOutcome::refused(&add_owned, "denied");
        }
        let pin = add_owned.pin == Some(true);
        let Ok(added) = crate::agents::workspaces::add(&canonical, pin) else {
            return TaskWorkspaceAddOutcome::refused(&add_owned, "failed");
        };
        if added.hidden {
            let _ = crate::agents::workspaces::set_hidden(&added.path, false);
        }
        let existing: Vec<_> = crate::agents::workspaces::list()
            .into_iter()
            .filter(|w| Path::new(&w.path).is_dir())
            .collect();
        let (visible, visible_ids, hidden, hidden_ids) = split_workspace_options(existing);
        let added_id = workspace_id(&added.path);
        let added_opt = visible
            .iter()
            .find(|w| w.id == added_id)
            .cloned()
            .unwrap_or(WorkspaceOption {
                id: added_id,
                subtitle: parent_label(&added.path, &crate::paths::home()),
                label: added.label,
                pinned: added.pinned || pin,
                last_used_at: added.last_used_at as i64 * 1000,
            });
        TaskWorkspaceAddOutcome {
            result: TaskWorkspaceAddResult {
                client_msg_id: add_owned.client_msg_id,
                ok: true,
                error: None,
                workspace: Some(added_opt),
                workspaces: Some(visible),
                hidden_workspaces: (!hidden.is_empty()).then_some(hidden),
            },
            workspaces: visible_ids,
            hidden_workspaces: hidden_ids,
        }
    })
    .await
    .unwrap_or_else(|_| TaskWorkspaceAddOutcome::refused(add, "failed"))
}

/// The TODOs of the project a workspace belongs to, with the same row cap as the phone's todo tab.
pub(super) fn todos(workspace: &str) -> TodoChoices {
    let project = crate::project::detect_from(Path::new(workspace));
    crate::todo_sync::service::before_read(&project);
    todo_choices(crate::todos::list(&project))
}

fn todo_choices(entries: Vec<crate::todos::TodoEntry>) -> TodoChoices {
    let total = entries.len();
    let mut todos: Vec<_> = entries
        .into_iter()
        .take(crate::ios::wire::TODO_MAX_PENDING)
        .map(|todo| TodoOption {
            id: todo.id,
            text: clip(&todo.text, TODO_PREVIEW_CHARS),
            // The ⚡ flag is retired; the field stays on the wire for phones that still decode it.
            auto: false,
            attachments: todo.attachments.len() as u64,
        })
        .collect();
    let mut preview_chars = TODO_PREVIEW_CHARS;
    while serde_json::to_vec(&todos).map_or(usize::MAX, |json| json.len())
        > TODO_OPTIONS_BYTES_BUDGET
    {
        if preview_chars > 1 {
            // Shorten previews before dropping any choices. Launch resolves the full text by id.
            preview_chars /= 2;
            for todo in &mut todos {
                todo.text = clip(&todo.text, preview_chars);
            }
        } else {
            // Even pathological stored ids must not make the whole response unsendable.
            todos.pop();
        }
    }
    TodoChoices {
        overflow: total.saturating_sub(todos.len()) as u64,
        todos,
    }
}

pub(super) async fn skills(
    workspace: &str,
    agent_kind: &str,
    force_reload: bool,
) -> TaskSkillsReply {
    let Some(kind) = AgentKind::parse(agent_kind) else {
        return TaskSkillsReply::failed();
    };
    let workspace = PathBuf::from(workspace);
    let load = tokio::task::spawn_blocking(move || {
        let route = codex_desktop::resolve_launch(kind, None, None)?;
        skill_catalog::list_task_skills(kind, route, &workspace, force_reload)
    });
    match tokio::time::timeout(SKILLS_CATALOG_WAIT, load).await {
        Ok(Ok(Ok(catalog))) => TaskSkillsReply {
            status: "ok".into(),
            delivery_mode: catalog.delivery_mode,
            truncated: catalog.truncated,
            skills: catalog.skills,
        },
        _ => TaskSkillsReply::failed(),
    }
}

/// The permission a launch will use, or `None` when the phone asked for something the Mac's
/// setting no longer allows (the phone's options are stale).
fn effective_permission(
    mode: AgentTaskPermission,
    kind: AgentKind,
    requested: &str,
) -> Option<LaunchPermission> {
    if kind == AgentKind::Pi {
        return Some(LaunchPermission::AgentDefault);
    }
    let requested = match requested {
        "default" => LaunchPermission::AgentDefault,
        "yolo" => LaunchPermission::Yolo,
        _ => return None,
    };
    let fixed = match mode {
        AgentTaskPermission::Ask => return Some(requested),
        AgentTaskPermission::AgentDefault => LaunchPermission::AgentDefault,
        AgentTaskPermission::Yolo => LaunchPermission::Yolo,
    };
    (fixed == requested).then_some(fixed)
}

/// Remembers a terminal launch so the Agent's first turn can be matched back to the phone.
fn register_pending(
    state: &Arc<ServerState>,
    record: &LaunchRecord,
    phone_id: &str,
    client_msg_id: &str,
) {
    state
        .pending_launches
        .lock()
        .unwrap()
        .push(PendingLaunchWatch {
            id: record.id.clone(),
            channel: None,
            ios: Some((phone_id.to_string(), client_msg_id.to_string())),
            kind: record.kind,
            cwd: record.cwd.clone(),
            task_sha256: record.task_sha256.clone(),
            source_session_id: None,
            created_at: now_secs(),
            blocker: None,
            announced_blocker: None,
            rex_block: None,
        });
}

/// The mark a `task.create` asks for, checked against the vocabulary and cleaned the way every mark is. One that cannot be
/// stored is refused now, before anything starts: the person can still change it.
fn launch_mark(launch: &TaskLaunch) -> Result<Option<session_marks::Mark>, &'static str> {
    launch
        .mark
        .as_ref()
        .map(|view| {
            session_marks::validate(&super::ios_marks::mark_of(view)).map_err(|_| "markInvalid")
        })
        .transpose()
}

/// Puts the mark chosen for a task on the launch that is about to open its terminal: the first report of the Agent
/// under that launch id claims it (`session_edit::apply_launch_mark`).
fn arm_task_mark(
    state: &Arc<ServerState>,
    kind: AgentKind,
    launch_id: &str,
    mark: Option<&session_marks::Mark>,
) {
    let Some(mark) = mark else {
        return;
    };
    if let Err(error) = super::session_edit::arm_launch_mark(state, kind, launch_id, mark) {
        log(&format!("ios: task mark not armed: {error}"));
    }
}

/// Matches what the phone picked against the Agent's own model list and returns what the launch
/// should carry. A default pick never looks at a list. `Err` is `modelUnavailable` or
/// `effortUnavailable`: nothing is started with a model the Agent does not offer.
async fn resolve_pick(
    kind: AgentKind,
    source: Option<CatalogSource>,
    wanted: &ModelChoice,
) -> Result<ModelChoice, String> {
    if wanted.is_default() {
        return Ok(ModelChoice::default());
    }
    let Some(source) = source else {
        return Err(unavailable(wanted));
    };
    let key = source.cache_key();
    let current = source.clone();
    resolve_pick_with(
        catalog_cache(),
        kind,
        &key,
        CREATE_CATALOG_WAIT,
        move || source::load(&source),
        move |catalog| source::refresh_default(&current, catalog),
        wanted,
    )
    .await
}

/// The reason for a pick that cannot be checked against any list.
fn unavailable(wanted: &ModelChoice) -> String {
    let reason = if wanted.model.is_some() {
        crate::agents::model_catalog::ChoiceError::ModelUnavailable
    } else {
        crate::agents::model_catalog::ChoiceError::EffortUnavailable
    };
    reason.reason().to_string()
}

/// [`resolve_pick`] against `cache`, loading with `load`. A cached list that already holds the
/// pick is used as it is; one that does not is renewed once (waiting up to `wait`), and if that
/// fails or is late the older list stands. `current` brings a cached list up to date with the
/// Agent's configuration, and every check is made against that.
async fn resolve_pick_with(
    cache: &Arc<CatalogCache>,
    kind: AgentKind,
    key: &str,
    wait: Duration,
    load: impl FnOnce() -> Result<AgentCatalog, String> + Send + 'static,
    current: impl Fn(&AgentCatalog) -> AgentCatalog,
    wanted: &ModelChoice,
) -> Result<ModelChoice, String> {
    let catalog = cache
        .get_enough(key, wait, load, |catalog| {
            resolve_choice(kind, &current(catalog), wanted).is_ok()
        })
        .await
        .unwrap_or_default();
    resolve_choice(kind, &current(&catalog), wanted).map_err(|error| error.reason().to_string())
}

/// Starts a validated `task.create`. `Err` is a short reason for the phone.
pub(super) async fn create(state: &Arc<ServerState>, launch: TaskLaunch) -> Result<(), String> {
    let config = state.config_snapshot();
    task_gate_now(&config)
        .await
        .map_err(|block| block_reason(block).to_string())?;
    let kind = AgentKind::parse(&launch.agent_kind).ok_or("invalid")?;
    if !Path::new(&launch.workspace).is_dir() {
        return Err("workspaceGone".into());
    }
    let mark = launch_mark(&launch)?;
    // The catalog and the launcher must use the same route.
    let wanted = ModelChoice {
        speed: launch.speed,
        ..ModelChoice::new(launch.model.clone(), launch.effort.clone())
    };
    let want_source = !wanted.is_default();
    let (route, source) = tokio::task::spawn_blocking(move || {
        let readiness = agent_launch::readiness(kind);
        let route = agent_start::route_now(&readiness, true).ok_or("agentNotReady")?;
        let source = want_source
            .then(|| source::for_route(kind, route))
            .flatten();
        Ok::<_, &str>((route, source))
    })
    .await
    .map_err(|_| "agentNotReady")??;
    if let Some(gateway) = ios_gateway(state) {
        gateway.task_launching(&launch.phone_id, &launch.client_msg_id, route);
    }
    let permission = effective_permission(
        config.agent_tasks.permission_prompt,
        kind,
        &launch.permission,
    )
    .ok_or("permissionChanged")?;
    let skills = if launch.skills.is_empty() {
        Vec::new()
    } else {
        let workspace = launch.workspace.clone();
        let names = launch.skills;
        tokio::task::spawn_blocking(move || {
            skill_catalog::resolve_selected_skills(kind, route, Path::new(&workspace), &names)
        })
        .await
        .map_err(|_| "skillUnavailable")??
    };
    let project = crate::project::detect_from(Path::new(&launch.workspace));
    let todo = match launch.todo_id.as_deref() {
        Some(id) => Some(
            crate::todos::list(&project)
                .into_iter()
                .find(|todo| todo.id == id)
                .ok_or("todoGone")?,
        ),
        None => None,
    };
    let task = resolve_task_body(
        Lang::current(),
        todo.as_ref(),
        Some(&launch.text),
        !skills.is_empty(),
    )
    .map_err(|_| "invalid")?;
    // The last check: it may wait for the Agent's own model list. The launch carries what that
    // list resolved the pick to, not what the phone wrote.
    if wanted.speed.is_some() {
        let runtime = source.as_ref().ok_or("speedUnavailable")?.clone();
        let cwd = launch.workspace.clone();
        let pick = wanted.clone();
        tokio::task::spawn_blocking(move || {
            crate::codex_desktop::validate_task_speed(
                Path::new(&runtime.executable),
                runtime.codex_home.as_deref().ok_or("speedUnavailable")?,
                Path::new(&cwd),
                &pick,
                source::LISTING_TIMEOUT,
            )
        })
        .await
        .map_err(|_| "speedUnavailable")?
        .map_err(|_| "speedUnavailable")?;
    }
    let choice = resolve_pick(kind, source, &wanted).await?;

    // Asking for work from the phone makes it the place to answer what the Agent asks next, the
    // same as `/new` does for the IM it was typed in.
    let _ = set_active_channel(state, "ios").await;

    let phone_id = launch.phone_id.clone();
    let client_msg_id = launch.client_msg_id.clone();
    let spec = TaskSpec {
        files: launch
            .files
            .iter()
            .map(|f| f.path.to_string_lossy().into_owned())
            .collect(),
        channel: "ios".to_string(),
        source_target: launch.phone_id,
        workspace: launch.workspace,
        kind,
        permission,
        target: Some(route),
        task,
        skills,
        // Resolved against the Agent's model list above; a default pick stays default.
        choice,
        allow_max: launch.allow_max,
    };
    let result = start_task(state, spec, |record| {
        register_pending(state, record, &phone_id, &client_msg_id);
        // Armed before the terminal opens, so the Agent's first report finds it. Only a terminal launch gets here: a
        // task on another route starts without the mark, which `AgentOption::mark_preset` told the phone beforehand.
        arm_task_mark(state, kind, &record.id, mark.as_ref());
    })
    .await;
    state.watch.notify.notify_one();
    match result {
        Ok(Started::Terminal(_)) => Ok(()),
        Ok(Started::Desktop(answer)) => {
            // A desktop app or a connected host can name the session right away.
            if let (Some(sid), Some(gateway)) = (answer["sessionId"].as_str(), ios_gateway(state)) {
                gateway.task_matched(&phone_id, &client_msg_id, &agent_key(kind, sid));
            }
            Ok(())
        }
        Err(StartError::Message(message)) => {
            // Desktop errors can contain local paths, including Todo attachments.
            log(&format!("ios: task launch failed: {message}"));
            Err(String::new())
        }
        Err(StartError::MaxRequired(_)) => Err(agent_launch::MaxRequired::REASON.into()),
        Err(StartError::Terminal(error)) => {
            log(&format!("ios: task launch failed: {error:#}"));
            Err("terminalFailed".into())
        }
    }
}

#[cfg(test)]
mod model_tests;

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn task_skills_list_uses_the_shared_caps_and_omits_local_paths() {
        let workspace = tempfile::tempdir().unwrap();
        let commands = workspace.path().join(".claude/commands");
        std::fs::create_dir_all(&commands).unwrap();
        let description = "界".repeat(161);
        for index in 0..201 {
            std::fs::write(
                commands.join(format!("p3-skill-{index:03}.md")),
                format!("---\ndescription: {description}\n---\nRun the checks."),
            )
            .unwrap();
        }
        let reply = skills(workspace.path().to_str().unwrap(), "claude", true).await;
        assert_eq!(reply.status, "ok");
        assert_eq!(
            reply.delivery_mode,
            crate::ios::wire::SkillDeliveryMode::FirstNativeRestGuided
        );
        assert!(reply.truncated);
        assert_eq!(reply.skills.len(), 200);
        assert_eq!(
            serde_json::to_value(&reply.skills[0]).unwrap(),
            serde_json::json!({
                "name": "p3-skill-000",
                "scope": "project",
                "description": "界".repeat(160),
            })
        );

        let unknown = skills(workspace.path().to_str().unwrap(), "unknown", false).await;
        assert_eq!(unknown.status, "failed");
        assert!(unknown.skills.is_empty());
    }

    fn todo_entry(index: usize, text: &str) -> crate::todos::TodoEntry {
        crate::todos::TodoEntry {
            id: format!("00000000-0000-0000-0000-{index:012}"),
            text: text.into(),
            created_at_ms: index as u64,
            agent_kind: None,
            attachments: Vec::new(),
            ..Default::default()
        }
    }

    #[test]
    fn task_todos_include_choices_beyond_the_im_menu_limit() {
        let entries: Vec<_> = (0..15)
            .map(|i| todo_entry(i, &format!("task {i}")))
            .collect();
        let choices = todo_choices(entries.clone());
        assert_eq!(choices.overflow, 0);
        assert_eq!(choices.todos.len(), 15);
        for (choice, entry) in choices.todos.iter().zip(&entries) {
            assert_eq!(choice.id, entry.id);
            assert_eq!(choice.text, entry.text);
            assert!(!choice.auto, "the retired ⚡ flag is never offered");
        }
        // The id the phone selects is the link target even outside the first ten choices.
        let selected = &choices.todos[14];
        let entry = entries.iter().find(|todo| todo.id == selected.id).unwrap();
        let resolved =
            resolve_task_body(Lang::En, Some(entry), Some("also verify it"), false).unwrap();
        assert_eq!(
            resolved,
            format!(
                "Please work on [task 14](askhuman://todo/{}).\n\nalso verify it",
                entry.id
            )
        );
    }

    #[test]
    fn task_todos_share_the_todo_tabs_cap_and_report_the_remainder() {
        let cap = crate::ios::wire::TODO_MAX_PENDING;
        let choices = todo_choices((0..cap + 5).map(|i| todo_entry(i, "task")).collect());
        assert_eq!(choices.todos.len(), cap);
        assert_eq!(choices.overflow, 5);
        assert_eq!(choices.todos.last().unwrap().id, todo_entry(cap - 1, "").id);
        let empty = todo_choices(Vec::new());
        assert!(empty.todos.is_empty());
        assert_eq!(empty.overflow, 0);
    }

    #[test]
    fn task_todos_shorten_large_previews_without_losing_choices() {
        for text in ["待".repeat(600), "\u{0001}".repeat(600)] {
            let choices = todo_choices(
                (0..crate::ios::wire::TODO_MAX_PENDING)
                    .map(|i| todo_entry(i, &text))
                    .collect(),
            );
            assert_eq!(choices.todos.len(), crate::ios::wire::TODO_MAX_PENDING);
            assert_eq!(choices.overflow, 0);
            assert!(choices.todos.iter().all(|todo| todo.text.ends_with('…')));
            let message = crate::ios::wire::TaskTodos {
                workspace_id: workspace_id("/w/app"),
                todos: choices.todos,
                overflow: choices.overflow,
            };
            let bytes = serde_json::to_vec(&message).unwrap();
            assert!(bytes.len() < crate::ios::wire::MAX_PLAIN_BYTES);
            assert_eq!(
                serde_json::from_slice::<crate::ios::wire::TaskTodos>(&bytes).unwrap(),
                message
            );
        }
    }

    #[test]
    fn task_todos_keep_full_previews_when_the_list_fits() {
        let text = "a".repeat(TODO_PREVIEW_CHARS + 20);
        let choices = todo_choices(
            (0..crate::ios::wire::TODO_MAX_PENDING)
                .map(|i| todo_entry(i, &text))
                .collect(),
        );
        assert_eq!(choices.overflow, 0);
        assert!(choices.todos.iter().all(|todo| {
            todo.text.chars().count() == TODO_PREVIEW_CHARS && todo.text.ends_with('…')
        }));
    }

    #[test]
    fn workspace_ids_are_stable_and_distinct() {
        assert_eq!(workspace_id("/a/b"), workspace_id("/a/b"));
        assert_ne!(workspace_id("/a/b"), workspace_id("/a/c"));
        assert_eq!(workspace_id("/a/b").len(), 16);
    }

    #[test]
    fn parent_labels_abbreviate_only_whole_home_components() {
        let home = Path::new("/work/me");
        assert_eq!(parent_label("/work/me/repo", home), "~");
        assert_eq!(parent_label("/work/me/Work/repo", home), "~/Work");
        assert_eq!(parent_label("/work/member/repo", home), "/work/member");
    }

    #[cfg(windows)]
    #[test]
    fn canonical_workspace_paths_match_their_ordinary_spelling() {
        let workspace = r"\\?\C:\Users\me\Work\Repo";
        assert_eq!(
            workspace_id(workspace),
            workspace_id("c:/users/me/work/repo")
        );
        assert_eq!(parent_label(workspace, Path::new(r"C:\Users\me")), "~/Work");
    }

    #[test]
    fn the_mac_setting_decides_what_the_phone_may_ask_for() {
        use AgentTaskPermission::*;
        let allowed = |mode, kind, requested: &str| effective_permission(mode, kind, requested);
        // Asking: the phone chooses.
        assert_eq!(
            allowed(Ask, AgentKind::Claude, "yolo"),
            Some(LaunchPermission::Yolo)
        );
        assert_eq!(
            allowed(Ask, AgentKind::Claude, "default"),
            Some(LaunchPermission::AgentDefault)
        );
        // A fixed setting is not overridden, and a stale request is refused instead of changed.
        assert_eq!(
            allowed(AgentDefault, AgentKind::Claude, "default"),
            Some(LaunchPermission::AgentDefault)
        );
        assert_eq!(allowed(AgentDefault, AgentKind::Claude, "yolo"), None);
        assert_eq!(
            allowed(Yolo, AgentKind::Claude, "yolo"),
            Some(LaunchPermission::Yolo)
        );
        assert_eq!(allowed(Yolo, AgentKind::Claude, "default"), None);
        // Pi has no permission step at all.
        assert_eq!(
            allowed(Yolo, AgentKind::Pi, "yolo"),
            Some(LaunchPermission::AgentDefault)
        );
        assert_eq!(allowed(Ask, AgentKind::Claude, "root"), None);
    }

    fn agent(kind: &str, ready: bool, models: &[&str]) -> AgentOption {
        AgentOption {
            max_control: None,
            speed_control: None,
            mark_preset: None,
            kind: kind.into(),
            label: kind.into(),
            ready,
            subtitle: "cli".into(),
            permission_selectable: true,
            reason: None,
            models: Some(
                models
                    .iter()
                    .map(|id| ModelOption {
                        fast_supported: None,
                        max_required: None,
                        id: id.to_string(),
                        label: id.to_string(),
                        note: None,
                        efforts: None,
                        default_effort: None,
                    })
                    .collect(),
            ),
            default_model: None,
        }
    }

    /// Hints from synthetic data only: the CLI's own selection is the mixed model's Max variant.
    fn max_hints() -> crate::agents::cursor_max::Hints {
        use crate::agents::cursor_max::catalog::{fixtures, Selection};
        use crate::agents::cursor_max::{cli_config::CliState, Hints, Inputs};
        let cli = CliState {
            selected: Some(Selection {
                model: "mixed".into(),
                params: vec![
                    ("context".to_string(), "1m".to_string()),
                    ("effort".to_string(), "high".to_string()),
                ],
                max_mode: false,
            }),
            ..CliState::default()
        };
        Hints::new(
            crate::config::CursorMaxConfig::default(),
            Inputs {
                catalog: Some(fixtures::catalog(Some(false))),
                cli: Some(cli),
            },
        )
        .expect("the default settings control Max on the legacy plan")
    }

    #[test]
    fn max_hints_switch_on_the_control_and_mark_each_cursor_model() {
        let mut agents = vec![agent(
            "cursor",
            true,
            &["mixed-200k-high", "mixed-1m-high", "brand-new"],
        )];
        apply_max_hints(
            &mut agents,
            Some(&max_hints()),
            crate::agents::cursor_max::Target::Cli,
        );
        let cursor = &agents[0];
        assert_eq!(cursor.max_control, Some(true));
        let marks: Vec<_> = cursor
            .models
            .iter()
            .flatten()
            .map(|model| model.max_required)
            .collect();
        // Unknown stays absent: the phone must not read it as "does not need Max".
        assert_eq!(marks, [Some(false), Some(true), None]);
        // And "Default" says what Cursor itself would start with.
        assert_eq!(
            cursor.default_model.as_ref().and_then(|d| d.max_required),
            Some(true)
        );
    }

    #[test]
    fn without_hints_the_options_are_exactly_what_they_were() {
        let mut agents = vec![
            agent("cursor", true, &["mixed-1m-high"]),
            agent("claude", true, &["opus"]),
        ];
        let before = serde_json::to_value(&agents).unwrap();
        apply_max_hints(&mut agents, None, crate::agents::cursor_max::Target::Cli);
        assert_eq!(serde_json::to_value(&agents).unwrap(), before);
        // The wire leaves the new fields out altogether rather than sending nulls.
        assert!(before[0].get("maxControl").is_none());
        assert!(before[0]["models"][0].get("maxRequired").is_none());
    }

    #[test]
    fn only_a_ready_cursor_agent_gets_the_max_control() {
        let mut agents = vec![
            agent("cursor", false, &["mixed-1m-high"]),
            agent("claude", true, &["mixed-1m-high"]),
        ];
        let before = serde_json::to_value(&agents).unwrap();
        apply_max_hints(
            &mut agents,
            Some(&max_hints()),
            crate::agents::cursor_max::Target::Cli,
        );
        assert_eq!(serde_json::to_value(&agents).unwrap(), before);
    }

    #[test]
    fn blocks_have_stable_codes() {
        assert_eq!(block_reason(TaskBlock::Disabled), "disabled");
        assert_eq!(block_reason(TaskBlock::NotReady), "notReady");
        assert_eq!(block_reason(TaskBlock::NoTerminal), "noTerminal");
    }

    #[test]
    fn long_text_is_clipped_with_an_ellipsis() {
        assert_eq!(clip("  short  ", 10), "short");
        let clipped = clip(&"x".repeat(50), 10);
        assert_eq!(clipped.chars().count(), 10);
        assert!(clipped.ends_with('…'));
    }

    fn launch_with(mark: Option<crate::ios::wire::MarkView>) -> TaskLaunch {
        TaskLaunch {
            files: Vec::new(),
            speed: None,
            allow_max: false,
            phone_id: "phone".into(),
            client_msg_id: "task-1".into(),
            workspace: "/tmp".into(),
            agent_kind: "claude".into(),
            permission: "default".into(),
            todo_id: None,
            text: "build it".into(),
            skills: Vec::new(),
            model: None,
            effort: None,
            mark,
        }
    }

    fn view(glyph: &str, color: &str, label: &str) -> crate::ios::wire::MarkView {
        crate::ios::wire::MarkView {
            glyph: glyph.into(),
            color: color.into(),
            label: label.into(),
        }
    }

    #[test]
    fn a_mark_is_checked_and_cleaned_before_a_task_starts() {
        assert_eq!(launch_mark(&launch_with(None)), Ok(None));
        let cleaned = launch_mark(&launch_with(Some(view("f", "blue", " 前端 "))))
            .unwrap()
            .unwrap();
        assert_eq!(
            (
                cleaned.glyph.as_str(),
                cleaned.color.as_str(),
                cleaned.label.as_str()
            ),
            ("F", "blue", "前端")
        );
        // What the vocabulary does not have is refused with a code the phone can show.
        for bad in [
            view("🚀", "blue", ""),
            view("ab", "blue", ""),
            view("F", "chartreuse", ""),
            view("F", "blue", "123456789"),
        ] {
            assert_eq!(launch_mark(&launch_with(Some(bad))), Err("markInvalid"));
        }
    }

    #[test]
    fn the_mark_of_a_task_goes_on_the_session_that_reports_under_its_launch_id() {
        let dir = tempfile::tempdir().unwrap();
        let state = super::super::test_state(dir.path());
        crate::agents::session_marks::with_test_file(&dir.path().join("marks.json"), || {
            let mark = launch_mark(&launch_with(Some(view("R", "green", "发布"))))
                .unwrap()
                .unwrap();
            // Nothing chosen, nothing armed.
            arm_task_mark(&state, AgentKind::Claude, "L0", None);
            super::super::session_edit::apply_launch_mark(&state, AgentKind::Claude, "s0", "L0");
            assert_eq!(session_marks::get(AgentKind::Claude, "s0"), None);

            arm_task_mark(&state, AgentKind::Claude, "L1", Some(&mark));
            super::super::session_edit::apply_launch_mark(&state, AgentKind::Claude, "s1", "L1");
            assert_eq!(session_marks::get(AgentKind::Claude, "s1"), Some(mark));
        });
    }

    #[test]
    fn scoped_browse_enforces_roots_filters_dotfiles_and_blocks_symlink_escape() {
        let base = tempfile::tempdir().unwrap();
        let allowed = base.path().join("projects");
        let outside = base.path().join("outside");
        std::fs::create_dir_all(allowed.join("app-one").join(".git")).unwrap();
        std::fs::create_dir_all(allowed.join("app-two").join("sub")).unwrap();
        std::fs::create_dir_all(allowed.join(".ssh")).unwrap();
        std::fs::create_dir_all(allowed.join("node_modules")).unwrap();
        std::fs::write(allowed.join("README.md"), "file").unwrap();
        std::fs::create_dir_all(&outside).unwrap();
        #[cfg(unix)]
        std::os::unix::fs::symlink(&outside, allowed.join("escape-link")).unwrap();

        let roots = vec![allowed.to_string_lossy().to_string(), "/".to_string()];
        let canonical = canonical_browse_roots(&roots);
        assert_eq!(canonical.len(), 1);

        let known = std::collections::HashSet::new();
        assert_eq!(
            browse_workspaces_with(false, &roots, &known, None, None).status,
            "disabled"
        );

        let root_list = browse_workspaces_with(true, &roots, &known, None, None);
        assert_eq!(root_list.status, "ok");
        assert_eq!(root_list.entries.len(), 1);
        assert_eq!(root_list.entries[0].label, "projects");

        let children =
            browse_workspaces_with(true, &roots, &known, Some(&root_list.entries[0].path), None);
        assert_eq!(children.status, "ok");
        assert_eq!(children.breadcrumb, vec!["projects".to_string()]);
        let labels: Vec<&str> = children.entries.iter().map(|e| e.label.as_str()).collect();
        assert_eq!(labels, vec!["app-one", "app-two"]);
        assert!(children.entries[0].is_git_repo);
        assert!(!children.entries[1].is_git_repo);
        assert!(children.entries[1].has_children);

        // Outside path is denied even if passed directly.
        assert_eq!(
            browse_workspaces_with(true, &roots, &known, Some(&outside.to_string_lossy()), None)
                .status,
            "denied"
        );
    }
}
