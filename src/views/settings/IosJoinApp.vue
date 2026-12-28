<script setup lang="ts">
// Step 2: getting the AskHuman mobile app onto iOS (TestFlight) or Android (GitHub Releases APK)
// (docs/specs/ios-setup-experience.md §5). Both platforms render scannable QR codes through the
// same backend QR generator and cache SVGs by URL for this view instance.
import { computed, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { iosPairQr, openPath } from "../../lib/ipc";
import IosRich from "./IosRich.vue";
import { ANDROID_DOWNLOAD_URL, IOS_JOIN_URL } from "./iosLinks";
import SSeg from "./shell/SSeg.vue";

type MobilePlatform = "ios" | "android";

const props = withDefaults(defineProps<{ preview?: boolean }>(), { preview: false });
const emit = defineEmits<{ done: [] }>();

const { t } = useI18n();

const platform = ref<MobilePlatform>("ios");
const platformOptions = computed(() => [
  { value: "ios" as const, label: t("settings.channels.ios.app.platformIos"), testid: "ios-join-platform-ios" },
  { value: "android" as const, label: t("settings.channels.ios.app.platformAndroid"), testid: "ios-join-platform-android" },
]);

const activeUrl = computed(() => (platform.value === "android" ? ANDROID_DOWNLOAD_URL : IOS_JOIN_URL));

// Each URL never changes, so its QR SVG is drawn at most once per mount.
const qrCache = new Map<string, string>();
const qrSvg = ref("");
let disposed = false;

async function ensureQr(url: string) {
  const cached = qrCache.get(url);
  if (cached !== undefined) {
    qrSvg.value = cached;
    return;
  }
  qrSvg.value = "";
  try {
    const svg = await iosPairQr(url);
    qrCache.set(url, svg);
    if (!disposed && activeUrl.value === url) qrSvg.value = svg;
  } catch {
    /* no code: the link below still gets the phone there */
  }
}

onMounted(() => {
  void ensureQr(activeUrl.value);
});

const copyStatus = ref<"idle" | "copied" | "failed">("idle");
let timer: ReturnType<typeof setTimeout> | undefined;

watch(activeUrl, (url) => {
  copyStatus.value = "idle";
  clearTimeout(timer);
  void ensureQr(url);
});

async function copyLink() {
  const url = activeUrl.value;
  clearTimeout(timer);
  copyStatus.value = "idle";
  try {
    await navigator.clipboard.writeText(url);
    if (disposed || activeUrl.value !== url) return;
    copyStatus.value = "copied";
    timer = setTimeout(() => (copyStatus.value = "idle"), 1500);
  } catch {
    if (activeUrl.value === url) copyStatus.value = "failed";
  }
}
function openJoin() {
  void openPath(activeUrl.value);
}
onBeforeUnmount(() => {
  disposed = true;
  clearTimeout(timer);
});
</script>

<template>
  <div class="ios-join-wrap" :class="{ preview: props.preview }" data-testid="ios-join">
    <div class="ios-join-platform">
      <SSeg
        v-model="platform"
        :options="platformOptions"
        :label="t('settings.channels.ios.app.platformLabel')"
      />
    </div>
    <div class="ios-join">
      <div v-if="qrSvg" class="ios-qr" data-testid="ios-join-qr" v-html="qrSvg"></div>
      <div class="ios-side">
        <template v-if="platform === 'ios'">
          <ol class="ios-list">
            <li><IosRich :text="t('settings.channels.ios.app.install')" /></li>
            <li>{{ t("settings.channels.ios.app.join") }}</li>
            <li>{{ t("settings.channels.ios.app.open") }}</li>
          </ol>
          <p class="ios-subdesc">{{ t("settings.channels.ios.app.requires") }}</p>
        </template>
        <template v-else>
          <ol class="ios-list">
            <li><IosRich :text="t('settings.channels.ios.app.android.install')" /></li>
            <li>{{ t("settings.channels.ios.app.android.open") }}</li>
            <li><IosRich :text="t('settings.channels.ios.app.android.keepalive')" /></li>
          </ol>
          <p class="ios-subdesc">{{ t("settings.channels.ios.app.android.requires") }}</p>
          <p class="ios-subdesc ios-join-adb" data-testid="ios-join-adb">
            <IosRich :text="t('settings.channels.ios.app.android.adbHint')" />
          </p>
        </template>
        <div class="ios-links">
          <button class="btn" type="button" data-testid="ios-join-copy" @click="copyLink">
            {{ copyStatus === "copied" ? t("settings.channels.ios.app.linkCopied") : t("settings.channels.ios.app.copyLink") }}
          </button>
          <button class="btn" type="button" data-testid="ios-join-open" @click="openJoin">
            {{ t("settings.channels.ios.app.openLink") }}
          </button>
          <span class="spacer"></span>
          <button v-if="!props.preview" class="btn btn-primary" type="button" data-testid="ios-join-done" @click="emit('done')">
            {{ t("settings.channels.ios.app.done") }}
          </button>
        </div>
        <p v-if="copyStatus === 'failed'" class="result err" role="alert">
          {{ t("settings.channels.ios.app.copyFailed") }}
        </p>
      </div>
    </div>
  </div>
</template>
