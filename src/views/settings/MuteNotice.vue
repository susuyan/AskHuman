<script setup lang="ts">
import { useI18n } from "vue-i18n";
import { useSettingsContext } from "./context";
import SCallout from "./shell/SCallout.vue";

const { t } = useI18n();
const { muteBlocked, muteError, openBlockingRequest } = useSettingsContext();
</script>

<template>
  <SCallout v-if="muteBlocked" data-testid="mute-blocked">
    {{ muteBlocked.message }}
    <template v-if="muteBlocked.firstRequestId" #action>
      <button class="btn" type="button" @click="openBlockingRequest(muteBlocked.firstRequestId)">
        {{ t("agentMute.openPending") }}
      </button>
    </template>
  </SCallout>
  <SCallout v-if="muteError" tone="err">{{ muteError }}</SCallout>
</template>
