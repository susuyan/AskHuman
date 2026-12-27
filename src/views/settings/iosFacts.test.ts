// @vitest-environment node
// The iOS App card, the Agent guide and docs/wiki/ios-broker.md are three summaries of the same
// facts about the brokers (docs/specs/ios-setup-experience.md §7.5). The wiki is where a fact is kept
// and dated; this test catches the card drifting from it, in both languages. (The guide's own text is
// held to the same figures by a Rust test.)
import { describe, expect, it } from "vitest";
import wikiEn from "../../../docs/wiki/ios-broker.en.md?raw";
import wikiZh from "../../../docs/wiki/ios-broker.md?raw";
import setupEn from "../../../docs/wiki/ios-setup.en.md?raw";
import setupZh from "../../../docs/wiki/ios-setup.md?raw";
import androidGradle from "../../../android/app/build.gradle.kts?raw";
import iosProject from "../../../ios/project.yml?raw";
import { i18n } from "../../i18n";
import { IOS_BROKERS, brokerPreset } from "./iosBrokers";
import { ANDROID_DOWNLOAD_URL, IOS_JOIN_URL } from "./iosLinks";

const WIKI = { zh: wikiZh, en: wikiEn };
const LOCALES = ["zh", "en"] as const;

function text(path: string, locale: (typeof LOCALES)[number]): string {
  return String(i18n.global.t(`settings.channels.ios.${path}`, { acl: "" }, { locale }));
}

/** GitHub's anchor for a heading: lower case, punctuation dropped, spaces to hyphens. */
function slug(heading: string): string {
  return heading
    .trim()
    .toLowerCase()
    .replace(/[^\p{L}\p{N}\s_-]/gu, "")
    .replace(/\s/g, "-");
}

function anchors(markdown: string): string[] {
  return markdown
    .split("\n")
    .filter((line) => /^#{1,6} /.test(line))
    .map((line) => slug(line.replace(/^#+ /, "")));
}

describe("the figures of the hosted services", () => {
  // Each: where the card says it, and what the wiki says, per language.
  const FIGURES = [
    {
      what: "the free allowance of EMQX Cloud and what exceeding it costs",
      path: "guide.emqx.notice",
      zh: ["100 万连接分钟", "1 GB", "¥100"],
      en: ["1 million connection minutes", "1 GB", "¥100"],
    },
    {
      what: "the longest validity of a flespi token",
      path: "guide.flespi.step2",
      zh: ["8760 小时"],
      en: ["8760 hours"],
    },
    {
      what: "how long flespi keeps an idle account",
      path: "guide.flespi.notice",
      zh: ["60 天"],
      en: ["60 days"],
    },
    {
      what: "the Cloudflare Workers Free daily request allowance",
      path: "guide.cloudflare.notice",
      zh: ["10 万次请求"],
      en: ["100k requests/day"],
    },
  ] as const;

  for (const figure of FIGURES) {
    it(`agrees with the wiki on ${figure.what}`, () => {
      for (const locale of LOCALES) {
        for (const part of figure[locale]) {
          expect(text(figure.path, locale), `${locale} card: ${part}`).toContain(part);
          expect(WIKI[locale], `${locale} wiki: ${part}`).toContain(part);
        }
      }
    });
  }

  it("names the same ports as the wiki, and the same as the form fills in", () => {
    expect([brokerPreset("emqx").tlsPort, brokerPreset("emqx").wssPort]).toEqual([8883, 8084]);
    expect([brokerPreset("flespi").tlsPort, brokerPreset("flespi").wssPort]).toEqual([8883, 443]);
    expect([brokerPreset("cloudflare").tlsPort, brokerPreset("cloudflare").wssPort]).toEqual([0, 443]);
    expect([brokerPreset("custom").tlsPort, brokerPreset("custom").wssPort]).toEqual([8883, 8084]);
    for (const locale of LOCALES) {
      expect(text("guide.custom.step2", locale)).toContain("8883");
      expect(text("guide.custom.step2", locale)).toContain("8084");
      expect(text("broker.emqx.hint.timeout", locale)).toContain("8883");
      expect(text("broker.flespi.hint.timeout", locale)).toContain("443");
      expect(text("broker.cloudflare.hint.timeout", locale)).toContain("443");
      for (const port of ["8883", "8084", "443"]) expect(WIKI[locale], `${locale} wiki: ${port}`).toContain(port);
    }
  });

  it("writes an account's topic the way the wiki does, in both languages", () => {
    const words = {
      zh: { username: "用户名", number: "编号" },
      en: { username: "username", number: "number" },
    };
    for (const locale of LOCALES) {
      for (const preset of IOS_BROKERS.filter((p) => p.id !== "custom")) {
        const topic = `ah/<${text(`guide.word.${preset.aclWord}`, locale)}>/#`;
        expect(topic).toBe(`ah/<${words[locale][preset.aclWord]}>/#`);
        expect(WIKI[locale], `${locale} wiki: ${topic}`).toContain(topic);
      }
      expect(WIKI[locale]).toContain("pattern readwrite ah/%u/#");
    }
    // The chip copies exactly the line the wiki and the reference configuration give.
    expect(brokerPreset("custom").chips.mosquitto).toEqual({ value: "pattern readwrite ah/%u/#" });
  });

  it("points the wiki-linked steps at sections that exist in the wiki", () => {
    for (const locale of LOCALES) {
      for (const preset of IOS_BROKERS) {
        for (const link of Object.values(preset.links)) {
          if (!("anchor" in link)) continue;
          expect(anchors(WIKI[locale]), `${locale} (${preset.id}): ${link.anchor[locale]}`).toContain(
            link.anchor[locale],
          );
        }
      }
    }
  });
});

describe("what the card asks of the phone and the app", () => {
  it("names the iOS and Android versions the apps support", () => {
    expect(iosProject).toMatch(/deploymentTarget:\s*\n\s*iOS: "17\.0"/);
    expect(text("app.requires", "en")).toContain("iOS 17");
    expect(text("app.requires", "zh")).toContain("iOS 17");

    // API 26 corresponds to Android 8.0.
    expect(androidGradle).toMatch(/minSdk\s*=\s*26/);
    expect(text("app.android.requires", "en")).toContain("Android 8.0");
    expect(text("app.android.requires", "zh")).toContain("Android 8.0");
  });

  it("points iOS to the Pages landing site and Android to GitHub Releases", () => {
    expect(IOS_JOIN_URL).toBe("https://naituw.github.io/AskHuman/");
    expect(ANDROID_DOWNLOAD_URL).toBe("https://github.com/susuyan/AskHuman/releases/latest");
    for (const guide of [setupZh, setupEn]) {
      const install = guide.split("## 2.")[1]!.split("## 3.")[0]!;
      const [ios, android] = install.split("### Android");
      expect(ios).toContain(IOS_JOIN_URL);
      expect(android).toContain(ANDROID_DOWNLOAD_URL);
      expect(android).not.toContain(IOS_JOIN_URL);
      expect(android).not.toContain("TestFlight");
    }
  });

  it("puts Android notification permission after pairing and explains background delivery", () => {
    for (const locale of LOCALES) {
      const zh = locale === "zh";
      expect(text("app.android.install", locale)).toMatch(
        zh ? /Android 版本发布后.*GitHub Releases.*APK.*浏览器/ : /Android release.*APK.*GitHub Releases.*browser/,
      );
      expect(text("app.android.adbHint", locale)).toContain("adb install -r");
      expect(text("app.android.open", locale)).toMatch(zh ? /配对.*允许通知/ : /Pair.*allow notifications/);
      expect(text("app.android.keepalive", locale)).toMatch(
        zh ? /「Mac」页.*后台保活.*省电限制.*MQTT/ : /Macs tab.*Background keepalive.*battery restrictions.*MQTT/,
      );
    }
  });

  it("uses mobile headings and labels APNs troubleshooting as iOS only", () => {
    for (const guide of [setupZh, setupEn]) {
      expect(guide).toMatch(/^# .*iOS.*Android/);
      expect(guide).not.toMatch(/^## 2\..*iPhone/m);
      expect(guide).not.toContain("±15");
      const rows = guide.split("\n").filter((line) => line.startsWith("|") && /APNs|15 分钟|15 minutes/.test(line));
      expect(rows).toHaveLength(2);
      for (const row of rows) expect(row).toContain(guide === setupZh ? "仅 iOS" : "iOS only");
    }
    expect(setupZh).toContain("±5 分钟");
    expect(setupEn).toContain("±5 minutes");
    expect(setupZh).toMatch(/第二台 Mac.*「Mac」页打开 \*\*配对 Mac\*\*/);
    expect(setupZh).not.toContain("添加 Mac");
  });

  it("uses the commands the Agent prompt names", () => {
    for (const locale of LOCALES) {
      expect(text("agentPrompt", locale)).toContain("AskHuman channel ios --agent-guide");
    }
  });
});
