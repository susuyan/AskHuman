import { enableAutoUnmount, flushPromises, mount } from "@vue/test-utils";
import { ref } from "vue";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { i18n } from "../../i18n";
import type { AwaySnapshot } from "../../lib/types";
import type { SettingsRoute } from "./nav";
import { useAgentMute } from "./useAgentMute";

const ipc = vi.hoisted(() => ({
  awayApply: vi.fn(),
  awayCached: vi.fn(),
  focusRequest: vi.fn(),
}));
const events = vi.hoisted(() => ({ listen: vi.fn(), stop: vi.fn() }));
vi.mock("../../lib/ipc", () => ipc);
vi.mock("@tauri-apps/api/event", () => ({ listen: events.listen }));

const empty: AwaySnapshot = { sessions: [], escalatedWaiting: 0 };
const mutedAgents = [{ agent: "codex", sinceMs: 1, replies: 0 }];
const pendingBlocks = {
  total: 2,
  firstRequestId: "first",
  byAgent: { codex: { count: 1, firstRequestId: "second" } },
};
let mute: ReturnType<typeof useAgentMute>;
let push: (event: { payload: AwaySnapshot }) => void;

async function start() {
  const route = ref<SettingsRoute>({ page: "agents", child: "" });
  const wrapper = mount({
    setup() { mute = useAgentMute(route); },
    template: "<div />",
  }, { global: { plugins: [i18n] } });
  await flushPromises();
  return { wrapper, route };
}

enableAutoUnmount(afterEach);
beforeEach(() => {
  vi.resetAllMocks();
  i18n.global.locale.value = "en";
  ipc.awayApply.mockResolvedValue(empty);
  ipc.focusRequest.mockResolvedValue(undefined);
  events.listen.mockImplementation(async (_name, handler) => {
    push = handler;
    return events.stop;
  });
});

it("uses the cache if the initial read fails and never overwrites a newer event", async () => {
  let finish!: (snapshot: AwaySnapshot) => void;
  ipc.awayApply.mockRejectedValueOnce(new Error("offline"));
  ipc.awayCached.mockReturnValueOnce(new Promise(resolve => { finish = resolve; }));
  const { wrapper } = await start();
  expect(ipc.awayApply).toHaveBeenCalledExactlyOnceWith({ op: "state" });
  expect(ipc.awayCached).toHaveBeenCalledOnce();
  expect(events.listen).toHaveBeenCalledWith("away-updated", expect.any(Function));
  push({ payload: { ...empty, mutedAgents } });
  finish(empty);
  await flushPromises();
  expect(mute.isAgentMuted("codex")).toBe(true);
  wrapper.unmount();
  expect(events.stop).toHaveBeenCalledOnce();
});

it("uses cached mute state and preserves it if the change fails", async () => {
  ipc.awayApply.mockRejectedValue(new Error("offline"));
  ipc.awayCached.mockResolvedValue({ ...empty, mutedAgents });
  await start();
  expect(mute.isAgentMuted("codex")).toBe(true);
  await mute.toggleAgentMute("codex");
  expect(mute.isAgentMuted("codex")).toBe(true);
  expect(mute.muteBusy.value).toBe(false);
  expect(mute.muteError.value).toContain("offline");
});

it("lets the daemon accept a mute despite stale host and Agent counts", async () => {
  ipc.awayApply.mockResolvedValueOnce({ ...empty, pendingBlocks });
  await start();
  expect(mute.hostPendingBlock.value?.count).toBe(2);
  expect(mute.agentPendingBlock("codex")?.count).toBe(1);
  expect(mute.pendingHint()).toBe("2 pending requests");
  expect(mute.pendingHint("codex")).toBe("1 pending request");
  expect(mute.pendingHint("claude")).toBeUndefined();
  expect(mute.muteBlocked.value).toBeNull();
  ipc.awayApply.mockResolvedValueOnce({ ...empty, mutedAgents, pendingBlocks });
  await mute.toggleAgentMute("codex");
  expect(ipc.awayApply).toHaveBeenLastCalledWith({ op: "agentMute", agent: "codex", muted: true });
  expect(mute.isAgentMuted("codex")).toBe(true);
  ipc.awayApply.mockResolvedValueOnce({ ...empty, global: { muteAll: true, sinceMs: 2, replies: 0 }, mutedAgents });
  await mute.toggleHostMute();
  expect(ipc.awayApply).toHaveBeenLastCalledWith({ op: "setGlobal", mode: "mute" });
  expect(mute.hostMuted.value).toBe(true);
  expect(mute.muteBlocked.value).toBeNull();
});

it("shows the rejection for the requested scope and opens the request the daemon named", async () => {
  ipc.awayApply.mockResolvedValueOnce({ ...empty, pendingBlocks });
  await start();
  ipc.awayApply.mockResolvedValueOnce({ ...empty, blocked: { count: 3, firstRequestId: "host" } });
  await mute.toggleHostMute();
  expect(mute.muteBlocked.value).toMatchObject({
    message: "Answer 3 pending requests before muting.", firstRequestId: "host",
  });
  ipc.awayApply.mockResolvedValueOnce({ ...empty, blocked: { count: 1, firstRequestId: "agent" } });
  await mute.toggleAgentMute("codex");
  expect(mute.muteBlocked.value).toMatchObject({
    message: "Answer 1 pending request before muting.", firstRequestId: "agent",
  });
  await mute.openBlockingRequest(mute.muteBlocked.value!.firstRequestId!);
  expect(ipc.focusRequest).toHaveBeenCalledExactlyOnceWith("agent");
  await mute.toggleAgentMute("claude");
  expect(ipc.awayApply).toHaveBeenLastCalledWith({ op: "agentMute", agent: "claude", muted: true });
  expect(mute.muteBlocked.value).toBeNull();
});

it("explains request restoration in both languages and allows an immediate retry", async () => {
  await start();
  ipc.awayApply.mockResolvedValueOnce({ ...empty, blocked: { reason: "restoring", count: 0 } });
  await mute.toggleAgentMute("codex");
  expect(mute.muteBlocked.value?.message).toBe("Still restoring pending requests. Try again in a moment.");
  i18n.global.locale.value = "zh";
  expect(mute.muteBlocked.value?.message).toBe("正在恢复待处理请求，请稍后再试");
  ipc.awayApply.mockResolvedValueOnce({ ...empty, mutedAgents });
  await mute.toggleAgentMute("codex");
  expect(mute.isAgentMuted("codex")).toBe(true);
  expect(mute.muteBlocked.value).toBeNull();
});

it("shows a daemon rejection and clears it when the request is resolved", async () => {
  await start();
  ipc.awayApply.mockResolvedValueOnce({ ...empty, blocked: { count: 1, firstRequestId: "new" } });
  await mute.toggleHostMute();
  expect(ipc.awayApply).toHaveBeenLastCalledWith({ op: "setGlobal", mode: "mute" });
  expect(mute.hostMuted.value).toBe(false);
  expect(mute.muteBlocked.value?.firstRequestId).toBe("new");
  push({ payload: empty });
  expect(mute.muteBlocked.value).toBeNull();
});

it("sends a single change and keeps the Agent active until the daemon accepts it", async () => {
  await start();
  let finish!: (snapshot: AwaySnapshot) => void;
  ipc.awayApply.mockReturnValueOnce(new Promise(resolve => { finish = resolve; }));
  const change = mute.toggleAgentMute("codex");
  await mute.toggleAgentMute("codex");
  expect(ipc.awayApply).toHaveBeenCalledTimes(2);
  expect(mute.muteBusy.value).toBe(true);
  expect(mute.isAgentMuted("codex")).toBe(false);
  finish({ ...empty, blocked: { count: 2, firstRequestId: "new" } });
  await change;
  i18n.global.locale.value = "zh";
  expect(mute.muteBlocked.value?.message).toBe("请先处理 2 条待处理请求，再开启静音。");
  expect(mute.isAgentMuted("codex")).toBe(false);
  expect(mute.muteBusy.value).toBe(false);
});

it("resumes the host and then the Agent even when both have pending requests", async () => {
  ipc.awayApply.mockResolvedValueOnce({
    ...empty, global: { sinceMs: 2, replies: 0, muteAll: true }, mutedAgents, pendingBlocks,
  });
  await start();
  const activeAway = { sinceMs: 3, replies: 0 };
  ipc.awayApply.mockResolvedValueOnce({ ...empty, global: activeAway, mutedAgents, pendingBlocks });
  await mute.toggleHostMute();
  expect(ipc.awayApply).toHaveBeenLastCalledWith({ op: "endMute", allAgents: false });
  expect(mute.awayState.value?.global).toEqual(activeAway);
  expect(mute.isAgentMuted("codex")).toBe(true);
  await mute.toggleAgentMute("codex");
  expect(ipc.awayApply).toHaveBeenLastCalledWith({ op: "agentMute", agent: "codex", muted: false });
  expect(mute.isAgentMuted("codex")).toBe(false);
});

it("refreshes on focus after answering a pending request outside Settings", async () => {
  ipc.awayApply.mockResolvedValueOnce({ ...empty, pendingBlocks });
  await start();
  ipc.awayApply.mockResolvedValueOnce({ ...empty, pendingBlocks, blocked: { count: 2, firstRequestId: "first" } });
  await mute.toggleHostMute();
  expect(mute.muteBlocked.value?.firstRequestId).toBe("first");
  window.dispatchEvent(new Event("focus"));
  await flushPromises();
  expect(mute.muteBlocked.value).toBeNull();
  await mute.toggleHostMute();
  expect(ipc.awayApply).toHaveBeenLastCalledWith({ op: "setGlobal", mode: "mute" });
});
