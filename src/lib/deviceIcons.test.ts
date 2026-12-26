import { describe, expect, it } from "vitest";
import { mount } from "@vue/test-utils";
import { createI18n } from "vue-i18n";
import enSecondary from "../i18n/en.secondary";
import { DEVICE_ICONS, effectiveDeviceIcon, normalizeDeviceIcon } from "./deviceIcons";
import DeviceIcon from "../components/DeviceIcon.vue";
import DeviceIconPicker from "../components/DeviceIconPicker.vue";

function makeI18n() {
  return createI18n({
    legacy: false,
    locale: "en",
    messages: { en: enSecondary },
  });
}

describe("deviceIcons", () => {
  it("normalizes canonical icons and falls back cleanly on unknown values", () => {
    expect(DEVICE_ICONS).toHaveLength(12);
    expect(normalizeDeviceIcon("Mac-Studio")).toBe("mac-studio");
    expect(normalizeDeviceIcon("  ipad ")).toBe("ipad");
    expect(normalizeDeviceIcon("android")).toBe("android");
    expect(normalizeDeviceIcon(" ANDROID-TABLET ")).toBe("android-tablet");
    expect(normalizeDeviceIcon("unknown-future-device")).toBeNull();
    expect(normalizeDeviceIcon("")).toBeNull();
    expect(normalizeDeviceIcon(null)).toBeNull();

    expect(effectiveDeviceIcon("server", "mac-mini", "imac")).toBe("server");
    expect(effectiveDeviceIcon("", "mac-mini", "imac")).toBe("mac-mini");
    expect(effectiveDeviceIcon("", "android", "iphone")).toBe("android");
    expect(effectiveDeviceIcon("unknown", "also-unknown", "iphone")).toBe("iphone");
  });

  it("renders DeviceIcon with normalized icon or fallback", () => {
    const w = mount(DeviceIcon, { props: { icon: "mac-studio", fallback: "imac" } });
    expect(w.get("svg").attributes("data-device-icon")).toBe("mac-studio");

    const android = mount(DeviceIcon, { props: { icon: "android", fallback: "iphone" } });
    expect(android.get("svg").attributes("data-device-icon")).toBe("android");
    expect(android.get("path").attributes("d")).toBeTruthy();

    const androidTablet = mount(DeviceIcon, { props: { icon: "android-tablet", fallback: "ipad" } });
    expect(androidTablet.get("svg").attributes("data-device-icon")).toBe("android-tablet");
    expect(androidTablet.get("path").attributes("d")).toBeTruthy();

    const fallback = mount(DeviceIcon, { props: { icon: "unrecognized", fallback: "iphone" } });
    expect(fallback.get("svg").attributes("data-device-icon")).toBe("iphone");
  });

  it("DeviceIconPicker marks default icon and emits empty string when selecting it", async () => {
    const w = mount(DeviceIconPicker, {
      props: {
        modelValue: "server",
        defaultIcon: "mac-mini",
        defaultKind: "detected",
        testid: "test-picker",
      },
      global: { plugins: [makeI18n()] },
    });

    expect(w.get('[data-testid="test-picker"] svg').attributes("data-device-icon")).toBe("server");
    await w.get('[data-testid="test-picker"]').trigger("click");
    expect(w.find('[data-testid="test-picker-menu"]').exists()).toBe(true);
    expect(w.findAll('[data-device-icon-option]')).toHaveLength(12);
    expect(w.get('[data-device-icon-option="mac-mini"]').text()).toContain("detected");
    expect(w.get('[data-device-icon-option="android"]').text()).toContain("Android");
    expect(w.get('[data-device-icon-option="android-tablet"]').text()).toContain("Android Tablet");

    await w.get('[data-device-icon-option="mac-studio"]').trigger("click");
    expect(w.emitted("select")?.[0]).toEqual(["mac-studio"]);

    await w.get('[data-testid="test-picker"]').trigger("click");
    await w.get('[data-device-icon-option="mac-mini"]').trigger("click");
    expect(w.emitted("select")?.[1]).toEqual([""]);
  });
});
