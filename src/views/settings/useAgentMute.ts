import { computed, onBeforeUnmount, onMounted, ref, watch, type Ref } from "vue";
import { useI18n } from "vue-i18n";
import { awayApply, awayCached, focusRequest } from "../../lib/ipc";
import type { AgentId, AwayOp, AwaySnapshot, MuteBlocked } from "../../lib/types";
import { muteBlockedMessage } from "../console/away";
import { useWindowListeners } from "../console/useWindowListeners";
import type { SettingsRoute } from "./nav";

/** The daemon owns mute state. Changing it never writes integration settings. */
export function useAgentMute(route: Ref<SettingsRoute>) {
  const { t } = useI18n();
  const { subscribe } = useWindowListeners();
  const awayState = ref<AwaySnapshot | null>(null);
  const hostMuted = computed(() => !!awayState.value?.global?.muteAll);
  const isAgentMuted = (id: AgentId) => !!awayState.value?.mutedAgents?.some(entry => entry.agent === id);
  // A request can end between a snapshot and a click. These counts are hints only.
  const hostPendingBlock = computed(() => {
    const pending = awayState.value?.pendingBlocks;
    return pending?.total ? { count: pending.total, firstRequestId: pending.firstRequestId } : null;
  });
  function agentPendingBlock(id: AgentId) {
    const block = awayState.value?.pendingBlocks?.byAgent?.[id];
    return block?.count ? block : null;
  }
  function pendingHint(id?: AgentId) {
    const pending = id ? agentPendingBlock(id) : hostPendingBlock.value;
    return pending ? t("agentMute.pending", pending.count) : undefined;
  }
  const saving = ref(false);
  const muteBusy = computed(() => saving.value || !awayState.value);
  const muteError = ref("");
  const blocked = ref<MuteBlocked | null>(null);
  const muteBlocked = computed(() => blocked.value && {
    message: muteBlockedMessage(blocked.value, t),
    firstRequestId: blocked.value.firstRequestId,
  });

  function accept(snapshot: AwaySnapshot) {
    awayState.value = snapshot;
    muteError.value = "";
    blocked.value = null;
  }

  const page = computed(() => route.value.page === "agents" && route.value.child !== "behavior"
    ? route.value.child : null);
  async function refresh() {
    if (page.value === null || saving.value) return;
    const initial = awayState.value;
    try {
      const snapshot = await awayApply({ op: "state" }).catch(() => awayCached());
      if (awayState.value === initial && !saving.value) accept(snapshot);
    } catch (error) {
      if (!awayState.value) muteError.value = String(error);
    }
  }

  watch(page, () => {
    blocked.value = null;
    muteError.value = "";
    void refresh();
  });
  onMounted(() => {
    void subscribe<AwaySnapshot>("away-updated", ({ payload }) => accept(payload))
      .catch(error => console.warn("away listener failed", error));
    // The console owns the live subscription and may be closed while Settings is open.
    window.addEventListener("focus", refresh);
    void refresh();
  });
  onBeforeUnmount(() => window.removeEventListener("focus", refresh));

  async function applyMute(op: AwayOp) {
    if (muteBusy.value) return;
    muteError.value = "";
    blocked.value = null;

    const from = page.value;
    saving.value = true;
    try {
      const snapshot = await awayApply(op);
      accept(snapshot);
      if (from === page.value) blocked.value = snapshot.blocked ?? null;
    } catch (error) {
      muteError.value = String(error);
    } finally {
      saving.value = false;
    }
  }

  async function openBlockingRequest(requestId: string) {
    try {
      await focusRequest(requestId);
    } catch (error) {
      muteError.value = String(error);
    }
  }

  return {
    awayState, hostMuted, isAgentMuted, hostPendingBlock, agentPendingBlock, pendingHint, muteBusy, muteBlocked, muteError,
    toggleHostMute: () => applyMute(hostMuted.value
      ? { op: "endMute", allAgents: false }
      : { op: "setGlobal", mode: "mute" }),
    toggleAgentMute: (id: AgentId) => applyMute({ op: "agentMute", agent: id, muted: !isAgentMuted(id) }),
    openBlockingRequest,
  };
}
