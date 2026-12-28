// The console's local mute controls and the per-session setting in the detail header.
import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { createI18n } from "vue-i18n";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import en from "../../i18n/en";
import { resetSessionMarksForTest } from "../../lib/sessionMarkStore";
import type { AwaySnapshot } from "../../lib/types";
import AgentsView from "../AgentsView.vue";

const mocks = vi.hoisted(() => {
  const listeners = new Map<string, Set<(event: { payload: unknown }) => void>>();
  return {
    listeners,
    invoke: vi.fn(),
    emitTauri(name: string, payload: unknown) {
      for (const fn of listeners.get(name) ?? []) fn({ payload });
    },
  };
});
vi.mock("@tauri-apps/api/core", () => ({ invoke: (...args: unknown[]) => mocks.invoke(...args), Channel: class {} }));
vi.mock("@tauri-apps/api/event", () => ({
  listen: vi.fn(async (name: string, handler: (event: { payload: unknown }) => void) => {
    let set = mocks.listeners.get(name);
    if (!set) mocks.listeners.set(name, (set = new Set()));
    set.add(handler);
    return () => {
      set?.delete(handler);
    };
  }),
}));
vi.mock("@tauri-apps/api/webview", () => ({ getCurrentWebview: () => ({ onDragDropEvent: vi.fn(async () => () => {}) }) }));
vi.mock("../../lib/desktopV7", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/desktopV7")>()),
  connectDesktopV7: vi.fn(async () => ({
    send: vi.fn(async () => undefined),
    uploadFiles: vi.fn(async () => []),
    onEvent: () => () => undefined,
    close: () => undefined,
  })),
}));

const session = (patch: Record<string, unknown> = {}) => ({
  kind: "claude", sessionId: "s1", title: "Fix the cache", cwd: "/work/app", startedAt: 1_700_000_000, lastActivity: 1_700_000_020, state: "idle", ...patch,
});
const own = (mode: "away" | "mute" | "normal") => ({ sessionKey: "sid:s1", mode, sinceMs: 1, replies: 0 });

describe("console mute and away controls", () => {
  const wrappers: VueWrapper[] = [];
  let away: AwaySnapshot = { global: null, sessions: [], escalatedWaiting: 0 };

  beforeEach(() => {
    mocks.listeners.clear();
    mocks.invoke.mockReset();
    localStorage.clear();
    resetSessionMarksForTest();
    away = { global: null, sessions: [], escalatedWaiting: 0 };
    mocks.invoke.mockImplementation(async (cmd: string) => {
      if (cmd === "agents_init") return { theme: "light", lang: "en", newTaskSupported: true, popupSubmitKey: "cmdEnter" };
      if (cmd === "session_marks_load" || cmd === "session_marks_remote_load") return {};
      if (cmd === "session_title_pinned") return false;
      if (cmd === "todos_list" || cmd === "todos_projects" || cmd === "new_task_projects") return [];
      if (cmd === "away_cached") return away;
      if (cmd === "away_apply") return away;
      if (cmd === "interject_peek") return { text: "", entries: 0, attachments: [] };
      return null;
    });
  });
  afterEach(() => {
    wrappers.splice(0).forEach((w) => w.unmount());
    document.body.innerHTML = "";
  });

  async function openConsole() {
    const wrapper = mount(AgentsView, { attachTo: document.body, global: { plugins: [createI18n({ legacy: false, locale: "en", fallbackLocale: "en", messages: { en } })] } });
    wrappers.push(wrapper);
    await flushPromises();
    return wrapper;
  }

  async function openMenu(state = "idle") {
    const wrapper = await openConsole();
    mocks.emitTauri("agents-updated", [session({ state })]);
    await flushPromises();
    await wrapper.get(".sess").trigger("click");
    await flushPromises();
    await wrapper.get("[data-testid='console-more']").trigger("click");
    await flushPromises();
    return wrapper;
  }

  async function openLocalControls() {
    const wrapper = await openConsole();
    await wrapper.get('[data-testid="console-filter"]').trigger("click");
    document.body.querySelector<HTMLButtonElement>('[data-testid="cross-away-trigger"]')!.click();
    await flushPromises();
    return wrapper;
  }
  const choices = () => [...document.body.querySelectorAll<HTMLButtonElement>(".inbox-row-menu [role='menuitemradio'][data-setting]")];
  const texts = () => choices().map((c) => c.textContent?.trim());
  const checked = () => choices().map((c) => c.getAttribute("aria-checked"));

  it("resumes only this Mac from its mute banner even without sessions or peers", async () => {
    const mutedAgents = [{ agent: "codex", sinceMs: 1, replies: 0 }];
    away = { ...away, global: { muteAll: true, sinceMs: 2, replies: 0 }, mutedAgents };
    const wrapper = await openConsole();
    mocks.emitTauri("agents-updated", []);
    await flushPromises();
    const banner = wrapper.get('[data-testid="mute-banner"]');
    expect(banner.text()).toContain("AskHuman is muted on this computer");
    expect(banner.text()).not.toContain("Codex");
    expect(wrapper.find('[data-testid="away-banner"]').exists()).toBe(false);
    expect(banner.get("button").text()).toBe("Resume takeover");
    away = { ...away, global: null };
    await banner.get("button").trigger("click");
    await flushPromises();
    expect(mocks.invoke).toHaveBeenCalledWith("away_apply", { op: { op: "endMute", allAgents: false } });
    expect(banner.text()).toContain("Codex");
    expect(banner.get("button").text()).toBe("Resume all");
  });

  it("ends only host mute from the local menu if away mode started since the last snapshot", async () => {
    away.global = { muteAll: true, sinceMs: 2, replies: 0 };
    const wrapper = await openLocalControls();
    mocks.emitTauri("agents-updated", [session()]);
    away = { ...away, global: { sinceMs: 3, replies: 0 } };
    await wrapper.get('[data-away-action="off"]').trigger("click");
    await flushPromises();
    expect(mocks.invoke).toHaveBeenCalledWith("away_apply", { op: { op: "endMute", allAgents: false } });
    expect(wrapper.get('[data-testid="away-banner-title"]').text()).toBe("Away mode is on");
  });

  it("resumes every muted Agent by name without ending away mode", async () => {
    const wrapper = await openConsole();
    const mutedAgents = ["codex", "claude"].map(agent => ({ agent, sinceMs: 1, replies: 0 }));
    away = { ...away, global: { sinceMs: 1, replies: 0 } };
    mocks.emitTauri("agents-updated", [session()]);
    mocks.emitTauri("away-updated", { ...away, mutedAgents });
    await flushPromises();
    const banner = wrapper.get('[data-testid="mute-banner"]');
    expect(banner.text()).toContain("Codex, Claude Code");
    expect(banner.get("button").text()).toBe("Resume all");
    await banner.get("button").trigger("click");
    await flushPromises();
    expect(mocks.invoke.mock.calls.filter(([cmd]) => cmd === "away_apply")).toEqual([
      ["away_apply", { op: { op: "agentMute", agent: "codex", muted: false } }],
      ["away_apply", { op: { op: "agentMute", agent: "claude", muted: false } }],
    ]);
    expect(wrapper.find('[data-testid="mute-banner"]').exists()).toBe(false);
    expect(wrapper.get('[data-testid="away-banner-title"]').text()).toBe("Away mode is on");
  });

  it("offers local mute without a Mac picker and links to a pending request on rejection", async () => {
    const wrapper = await openLocalControls();
    expect(wrapper.find('[data-testid="cross-away-scope"]').exists()).toBe(false);
    away = { ...away, blocked: { count: 1, firstRequestId: "req-1" } };
    await wrapper.get('[data-away-action="mute"]').trigger("click");
    await flushPromises();
    expect(mocks.invoke).toHaveBeenCalledWith("away_apply", { op: { op: "setGlobal", mode: "mute" } });
    expect(wrapper.find('[data-testid="mute-banner"]').exists()).toBe(false);
    const notice = wrapper.get('[data-testid="mute-blocked"]');
    expect(notice.text()).toContain("Answer 1 pending request before muting.");
    await notice.get("button").trigger("click");
    expect(mocks.invoke).toHaveBeenCalledWith("focus_request", { requestId: "req-1" });
    mocks.emitTauri("away-updated", { sessions: [], escalatedWaiting: 0 });
    await flushPromises();
    expect(wrapper.find('[data-testid="mute-blocked"]').exists()).toBe(false);
  });

  it("sends a local mute operation even when the cache still lists pending requests", async () => {
    away.pendingBlocks = { total: 2, firstRequestId: "first" };
    const wrapper = await openLocalControls();
    expect(wrapper.get('[data-away-action="mute"]').attributes("title")).toBe("2 pending requests");
    away = { global: { muteAll: true, sinceMs: 2, replies: 0 }, sessions: [], escalatedWaiting: 0 };
    await wrapper.get('[data-away-action="mute"]').trigger("click");
    await flushPromises();
    expect(mocks.invoke).toHaveBeenCalledWith("away_apply", { op: { op: "setGlobal", mode: "mute" } });
    expect(wrapper.find('[data-testid="mute-blocked"]').exists()).toBe(false);
    expect(wrapper.get('[data-testid="mute-banner"]').text()).toContain("AskHuman is muted on this computer");
  });

  it("shows a restoration notice without a count or a jump to a stale request", async () => {
    away.pendingBlocks = { total: 2, firstRequestId: "first" };
    const wrapper = await openLocalControls();
    away = { ...away, blocked: { count: 0, reason: "restoring" } };
    await wrapper.get('[data-away-action="mute"]').trigger("click");
    await flushPromises();
    const notice = wrapper.get('[data-testid="mute-blocked"]');
    expect(notice.text()).toBe("Still restoring pending requests. Try again in a moment.");
    expect(notice.find("button").exists()).toBe(false);
  });

  it("offers normal, away and off for this session, the usual one checked", async () => {
    await openMenu();
    expect(texts()).toEqual(["Normal", "Away mode (this session)", "Stop using AskHuman (this session)"]);
    expect(checked()).toEqual(["true", "false", "false"]);
  });

  it("checks the choice the session was given on its own", async () => {
    away = { global: null, sessions: [own("away")], escalatedWaiting: 0 };
    await openMenu();
    expect(checked()).toEqual(["false", "true", "false"]);
  });

  it("picking a choice puts it on the session and closes the menu", async () => {
    await openMenu();
    choices().find((c) => c.dataset.setting === "mute")!.click();
    await flushPromises();
    expect(mocks.invoke).toHaveBeenCalledWith("away_apply", { op: { op: "session", sessionKey: "sid:s1", setting: "mute" } });
    expect(document.body.querySelector(".inbox-row-menu")).toBeNull();
  });

  it("while away mode is on for everyone, the choices are about following it", async () => {
    away = { global: { sinceMs: 1, replies: 0 }, sessions: [], escalatedWaiting: 0 };
    await openMenu();
    expect(texts()).toEqual(["Follow global", "Always ask normally", "Stop using AskHuman (this session)"]);
    expect(checked()).toEqual(["true", "false", "false"]);
  });

  it("leaves a session that has ended without a setting", async () => {
    await openMenu("ended");
    expect(choices()).toHaveLength(0);
  });
});
