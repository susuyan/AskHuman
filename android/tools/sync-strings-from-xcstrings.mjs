#!/usr/bin/env node
// Generates Android string resources (English + Simplified Chinese) and a typed Kotlin catalog
// from the iOS String Catalogs (.xcstrings), giving Android 100% localization parity from one
// source of truth.
//
// Outputs:
//   android/core-design/src/main/res/values/strings.xml
//   android/core-design/src/main/res/values-zh-rCN/strings.xml
//   android/core-design/src/main/kotlin/com/naituw/humaninloop/design/AHStrings.generated.kt
//
// Usage:
//   node android/tools/sync-strings-from-xcstrings.mjs [--check]

import { createHash } from "node:crypto";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const HERE = path.dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = path.resolve(HERE, "../..");

const MAIN_XCSTRINGS = "ios/AskHuman/Resources/Localizable.xcstrings";
const NOTIF_XCSTRINGS = "ios/AskHumanNotification/Resources/Localizable.xcstrings";
const PERM_XCSTRINGS = "ios/AskHuman/Resources/InfoPlist.xcstrings";

const EN_XML_REL = "android/core-design/src/main/res/values/strings.xml";
const ZH_XML_REL = "android/core-design/src/main/res/values-zh-rCN/strings.xml";
const KT_CATALOG_REL = "android/core-design/src/main/kotlin/com/naituw/humaninloop/design/AHStrings.generated.kt";

// Explicit platform wording adaptations for Android while keeping paired Mac & iCloud copy intact.
const ANDROID_WORDING_OVERRIDES = new Map([
  [
    "main::Puts a button above every screen. Press and hold it, then slide to a shortcut and let go. Drag it to move it.",
    {
      en: "Tap the floating button to open developer tools. Drag it to move it.",
      zh: "\u8f7b\u70b9\u60ac\u6d6e\u6309\u94ae\u6253\u5f00\u5f00\u53d1\u8005\u5de5\u5177\uff0c\u62d6\u52a8\u53ef\u79fb\u52a8\u6309\u94ae\u3002",
    },
  ],
  [
    "main::The name your Macs show for this phone. It applies to pairings you make from now on.",
    {
      en: "Connected Macs receive the new name now. Other paired Macs receive it when they reconnect.",
      zh: "\u5df2\u8fde\u63a5\u7684 Mac \u4f1a\u7acb\u5373\u66f4\u65b0\u672c\u673a\u540d\u79f0\uff0c\u5176\u4ed6\u5df2\u914d\u5bf9\u7684 Mac \u4f1a\u5728\u91cd\u65b0\u8fde\u63a5\u540e\u66f4\u65b0\u3002",
    },
  ],
  [
    "main::Tap a note to see its passage. Swipe left to edit or delete. Annotations are sent to the Agent with your answer.",
    {
      en: "Tap a note to see its passage. Use the edit and delete buttons to change notes. Your annotations go to the Agent with your answer.",
      zh: "\u8f7b\u70b9\u9644\u6ce8\u53ef\u67e5\u770b\u5bf9\u5e94\u6bb5\u843d\uff0c\u8f7b\u70b9\u7f16\u8f91\u6216\u5220\u9664\u6309\u94ae\u53ef\u4fee\u6539\u9644\u6ce8\u3002\u9644\u6ce8\u4f1a\u968f\u56de\u7b54\u4e00\u8d77\u53d1\u7ed9 Agent\u3002",
    },
  ],
  [
    "main::Picked todos are sent as links with your answer and move to history when completed. Swipe right to complete, left to delete.",
    {
      en: "Picked todos go with your answer as links. Use the buttons to complete or delete a todo. Completed todos move to history.",
      zh: "\u9009\u4e2d\u7684\u5f85\u529e\u4f1a\u4ee5\u94fe\u63a5\u5f62\u5f0f\u968f\u56de\u7b54\u53d1\u51fa\u3002\u8f7b\u70b9\u6309\u94ae\u5b8c\u6210\u6216\u5220\u9664\u5f85\u529e\uff0c\u5df2\u5b8c\u6210\u7684\u5f85\u529e\u4f1a\u79fb\u5165\u5386\u53f2\u8bb0\u5f55\u3002",
    },
  ],
  [
    "main::Waiting for Apple",
    {
      en: "Waiting for push service",
      zh: "\u7b49\u5f85\u63a8\u9001\u670d\u52a1",
    },
  ],
  [
    "main::Label, e.g. Frontend / iOS release",
    {
      en: "Label, e.g. Frontend / Android release",
      zh: "\u6807\u7b7e\uff0c\u5982 \u524d\u7aef / Android \u53d1\u7248",
    },
  ],
]);

// Explicit readable IDs for InfoPlist permission descriptions.
const PERM_RESOURCE_IDS = new Map([
  ["NSCameraUsageDescription", "perm_camera_usage"],
  ["NSFaceIDUsageDescription", "perm_biometric_usage"],
  ["NSPhotoLibraryAddUsageDescription", "perm_photo_library_add_usage"],
]);

// Java keywords cannot be used directly as Android R.string / R.plurals identifiers.
const JAVA_RESERVED_KEYWORDS = new Set([
  "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
  "continue", "default", "do", "double", "else", "enum", "extends", "false", "final", "finally",
  "float", "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long",
  "native", "new", "null", "package", "private", "protected", "public", "return", "short", "static",
  "strictfp", "super", "switch", "synchronized", "this", "throw", "throws", "transient", "true",
  "try", "void", "volatile", "while",
]);

// Format specifier token regex covering Apple printf/ObjC specifiers used in .xcstrings.
const SPEC_TOKEN_RE = /%%|%(\d+\$)?(?:ll|l|h|hh|q|z|t|j)?([@dDuUxXoOfeEgGcCsSpFaA])/g;

function shortHash(text) {
  return createHash("sha256").update(text, "utf8").digest("hex").slice(0, 6);
}

/**
 * Converts Apple format specifiers (%@, %lld, %llu, %1$@, %1$lld) to Android java.util.Formatter
 * specifiers (%s, %d, %1$s, %1$d). When more than one argument appears without explicit positions,
 * converts them to sequential positional arguments (%1$s, %2$d) as required by aapt2.
 */
function convertFormatSpecifiers(raw) {
  const matches = [];
  SPEC_TOKEN_RE.lastIndex = 0;
  let m;
  while ((m = SPEC_TOKEN_RE.exec(raw)) !== null) {
    if (m[0] === "%%") continue;
    matches.push({
      index: m.index,
      length: m[0].length,
      pos: m[1] || null,
      conv: m[2],
    });
  }
  if (matches.length === 0) return raw;

  const needsPositional = matches.length > 1;
  let seq = 0;
  let out = "";
  let cursor = 0;

  for (const item of matches) {
    out += raw.slice(cursor, item.index);
    const androidType = mapConversionType(item.conv);
    if (item.pos) {
      out += `%${item.pos}${androidType}`;
    } else if (needsPositional) {
      seq += 1;
      out += `%${seq}$${androidType}`;
    } else {
      out += `%${androidType}`;
    }
    cursor = item.index + item.length;
  }
  out += raw.slice(cursor);
  return out;
}

function mapConversionType(conv) {
  switch (conv) {
    case "@":
    case "s":
    case "S":
      return "s";
    case "d":
    case "D":
    case "u":
    case "U":
      return "d";
    default:
      return conv;
  }
}

function hasFormatSpecifiers(text) {
  SPEC_TOKEN_RE.lastIndex = 0;
  let m;
  while ((m = SPEC_TOKEN_RE.exec(text)) !== null) {
    if (m[0] !== "%%") return true;
  }
  return false;
}

/**
 * Escapes a string value for Android strings.xml (aapt2 rules).
 */
function escapeAndroidXmlString(text) {
  let out = "";
  for (let i = 0; i < text.length; i += 1) {
    const ch = text[i];
    const code = text.charCodeAt(i);
    if (ch === "\\") {
      out += "\\\\";
    } else if (ch === "&") {
      out += "&amp;";
    } else if (ch === "<") {
      out += "&lt;";
    } else if (ch === ">") {
      out += "&gt;";
    } else if (ch === "'") {
      out += "\\'";
    } else if (ch === '"') {
      out += '\\"';
    } else if (ch === "\n") {
      out += "\\n";
    } else if (ch === "\t") {
      out += "\\t";
    } else if (ch === "\r") {
      out += "\\r";
    } else if (code === 0x00a0) {
      out += "&#160;";
    } else {
      out += ch;
    }
  }
  if (out.startsWith("@") || out.startsWith("?")) {
    out = "\\" + out;
  }
  if (out.startsWith(" ") || out.endsWith(" ")) {
    out = `"${out}"`;
  }
  return out;
}

function sanitizeCommentText(text) {
  // Keep XML comments strictly ASCII and free of `--`.
  return text
    .replace(/[^\x20-\x7E]/g, " ")
    .replaceAll("--", "-")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 100);
}

function baseSlugForKey(sourceKey, prefix) {
  // Replace format tokens with readable placeholders before slugging.
  const prepped = sourceKey
    .replace(/%(?:\d+\$)?(?:ll)?[@du]/g, " arg ")
    .replaceAll("%", " pct ")
    .replaceAll("'", "")
    .replaceAll("\u2019", "")
    .toLowerCase();

  let slug = prepped
    .replace(/[^a-z0-9]+/g, "_")
    .replace(/^_+|_+$/g, "")
    .replace(/_+/g, "_");

  let truncated = false;
  const maxSlugLen = 52;
  if (slug.length > maxSlugLen) {
    const cut = slug.slice(0, maxSlugLen);
    const lastSep = cut.lastIndexOf("_");
    slug = lastSep >= 24 ? cut.slice(0, lastSep) : cut.replace(/_+$/, "");
    truncated = true;
  }

  if (!slug) {
    slug = `sym_${shortHash(sourceKey)}`;
  } else {
    if (/^[0-9]/.test(slug)) {
      slug = `n_${slug}`;
    }
    if (truncated) {
      slug = `${slug}_${shortHash(sourceKey)}`;
    }
  }

  const combined = prefix ? `${prefix}${slug}` : slug;
  return JAVA_RESERVED_KEYWORDS.has(combined) ? `str_${combined}` : combined;
}

function allocateResourceName(sourceKey, prefix, explicitName, usedNames) {
  if (explicitName) {
    if (usedNames.has(explicitName)) {
      throw new Error(`duplicate explicit resource name: ${explicitName}`);
    }
    usedNames.add(explicitName);
    return explicitName;
  }
  let candidate = baseSlugForKey(sourceKey, prefix);
  if (usedNames.has(candidate)) {
    candidate = `${candidate}_${shortHash(`${prefix}::${sourceKey}`)}`;
  }
  let counter = 2;
  while (usedNames.has(candidate)) {
    candidate = `${candidate}_${counter}`;
    counter += 1;
  }
  usedNames.add(candidate);
  return candidate;
}

function loadEntries(root) {
  const mainDoc = JSON.parse(readFileSync(path.join(root, MAIN_XCSTRINGS), "utf8"));
  const notifDoc = JSON.parse(readFileSync(path.join(root, NOTIF_XCSTRINGS), "utf8"));
  const permDoc = JSON.parse(readFileSync(path.join(root, PERM_XCSTRINGS), "utf8"));

  const usedStringNames = new Set();
  const usedPluralNames = new Set();
  const stringEntries = [];
  const pluralEntries = [];

  function ingestCatalog(tag, doc, prefix, explicitMap = null) {
    const keys = Object.keys(doc.strings).sort((a, b) => (a < b ? -1 : a > b ? 1 : 0));
    for (const key of keys) {
      const entry = doc.strings[key] || {};
      const locs = entry.localizations || {};
      const enLoc = locs.en || {};
      const zhLoc = locs["zh-Hans"] || {};

      const enPlurals = enLoc.variations?.plural || null;
      const zhPlurals = zhLoc.variations?.plural || null;

      if (enPlurals || zhPlurals) {
        const resName = allocateResourceName(key, prefix, null, usedPluralNames);
        const enItems = {};
        if (enPlurals) {
          for (const qty of Object.keys(enPlurals).sort()) {
            const rawVal = enPlurals[qty]?.stringUnit?.value ?? key;
            enItems[qty] = convertFormatSpecifiers(rawVal);
          }
        } else {
          enItems.other = convertFormatSpecifiers(enLoc.stringUnit?.value ?? key);
        }

        const zhItems = {};
        if (zhPlurals) {
          for (const qty of Object.keys(zhPlurals).sort()) {
            const rawVal = zhPlurals[qty]?.stringUnit?.value ?? enItems[qty] ?? key;
            zhItems[qty] = convertFormatSpecifiers(rawVal);
          }
        } else {
          const zhFallback = zhLoc.stringUnit?.value ?? enItems.other ?? key;
          zhItems.other = convertFormatSpecifiers(zhFallback);
        }

        pluralEntries.push({
          tag,
          sourceKey: key,
          resName,
          enItems,
          zhItems,
        });
      } else {
        const explicitName = explicitMap ? explicitMap.get(key) || null : null;
        const resName = allocateResourceName(key, prefix, explicitName, usedStringNames);
        const override = ANDROID_WORDING_OVERRIDES.get(`${tag}::${key}`);

        const rawEn = override ? override.en : (enLoc.stringUnit?.value ?? key);
        const rawZh = override ? override.zh : (zhLoc.stringUnit?.value ?? rawEn);

        const enVal = convertFormatSpecifiers(rawEn);
        const zhVal = convertFormatSpecifiers(rawZh);
        const formatted = hasFormatSpecifiers(enVal) || hasFormatSpecifiers(zhVal);

        stringEntries.push({
          tag,
          sourceKey: key,
          resName,
          enVal,
          zhVal,
          formatted,
        });
      }
    }
  }

  ingestCatalog("main", mainDoc, "");
  ingestCatalog("notif", notifDoc, "notif_");
  ingestCatalog("perm", permDoc, "", PERM_RESOURCE_IDS);

  return { stringEntries, pluralEntries };
}

function renderStringsXml(stringEntries, pluralEntries, locale) {
  const isZh = locale === "zh-rCN";
  const lines = [
    '<?xml version="1.0" encoding="utf-8"?>',
    "<!-- Generated by android/tools/sync-strings-from-xcstrings.mjs from iOS .xcstrings catalogs. Do not edit by hand. -->",
    "<resources>",
  ];

  for (const item of stringEntries) {
    const raw = isZh ? item.zhVal : item.enVal;
    const escaped = escapeAndroidXmlString(raw);
    const fmtAttr = !item.formatted && raw.includes("%") ? ' formatted="false"' : "";
    lines.push(`    <string name="${item.resName}"${fmtAttr}>${escaped}</string>`);
  }

  for (const item of pluralEntries) {
    const qtyMap = isZh ? item.zhItems : item.enItems;
    lines.push(`    <plurals name="${item.resName}">`);
    for (const qty of Object.keys(qtyMap).sort()) {
      const escaped = escapeAndroidXmlString(qtyMap[qty]);
      lines.push(`        <item quantity="${qty}">${escaped}</item>`);
    }
    lines.push("    </plurals>");
  }

  lines.push("</resources>");
  return lines.join("\n") + "\n";
}

function kotlinStringLiteral(text) {
  return (
    '"' +
    text
      .replaceAll("\\", "\\\\")
      .replaceAll('"', '\\"')
      .replaceAll("$", "\\$")
      .replaceAll("\n", "\\n")
      .replaceAll("\r", "\\r")
      .replaceAll("\t", "\\t") +
    '"'
  );
}

function renderKotlinCatalog(stringEntries, pluralEntries) {
  const lines = [
    "// Generated by android/tools/sync-strings-from-xcstrings.mjs from iOS .xcstrings catalogs.",
    "// Do not edit by hand; run `node android/tools/sync-strings-from-xcstrings.mjs` to regenerate.",
    "",
    "package com.naituw.humaninloop.design",
    "",
    "import androidx.annotation.PluralsRes",
    "import androidx.annotation.StringRes",
    "",
    "/**",
    " * Complete generated index of Android string and plural resource IDs synchronized from iOS",
    " * `Localizable.xcstrings`, `AskHumanNotification/Localizable.xcstrings`, and `InfoPlist.xcstrings`.",
    " *",
    " * Naming conventions:",
    " * - Main app strings: snake_case derived from English key (dot-namespaced keys replace `.` with `_`;",
    " *   long or colliding keys include a deterministic 6-char SHA-256 suffix).",
    " * - Notification strings: prefixed with `notif_` (preserves notification-specific Chinese phrasing).",
    " * - Permission descriptions: `perm_camera_usage`, `perm_biometric_usage`, `perm_photo_library_add_usage`.",
    " */",
    "object AHStrings {",
    `    const val totalStringCount: Int = ${stringEntries.length}`,
    `    const val totalPluralCount: Int = ${pluralEntries.length}`,
    "",
    "    /** Maps exact iOS main localization key -> Android @StringRes ID. */",
    "    val mainByIosKey: Map<String, Int> by lazy {",
    `        HashMap<String, Int>(${stringEntries.filter((e) => e.tag === "main").length * 2}).apply {`,
  ];

  for (const item of stringEntries) {
    if (item.tag !== "main") continue;
    lines.push(`            put(${kotlinStringLiteral(item.sourceKey)}, R.string.${item.resName})`);
  }
  lines.push("        }");
  lines.push("    }");
  lines.push("");

  lines.push("    /** Maps exact iOS notification localization key -> Android @StringRes ID. */");
  lines.push("    val notificationByIosKey: Map<String, Int> by lazy {");
  lines.push("        mapOf(");
  const notifItems = stringEntries.filter((e) => e.tag === "notif");
  notifItems.forEach((item, idx) => {
    const comma = idx < notifItems.length - 1 ? "," : "";
    lines.push(`            ${kotlinStringLiteral(item.sourceKey)} to R.string.${item.resName}${comma}`);
  });
  lines.push("        )");
  lines.push("    }");
  lines.push("");

  lines.push("    /** Maps exact iOS plural key -> Android @PluralsRes ID. */");
  lines.push("    val pluralByIosKey: Map<String, Int> by lazy {");
  lines.push("        mapOf(");
  pluralEntries.forEach((item, idx) => {
    const comma = idx < pluralEntries.length - 1 ? "," : "";
    lines.push(`            ${kotlinStringLiteral(item.sourceKey)} to R.plurals.${item.resName}${comma}`);
  });
  lines.push("        )");
  lines.push("    }");
  lines.push("");

  lines.push("    @StringRes");
  lines.push("    fun stringResOrNull(iosKey: String): Int? = mainByIosKey[iosKey]");
  lines.push("");
  lines.push("    @StringRes");
  lines.push("    fun notificationResOrNull(iosKey: String): Int? = notificationByIosKey[iosKey]");
  lines.push("");
  lines.push("    @PluralsRes");
  lines.push("    fun pluralResOrNull(iosKey: String): Int? = pluralByIosKey[iosKey]");
  lines.push("");
  lines.push("    object Permissions {");
  lines.push("        @StringRes val cameraUsage: Int = R.string.perm_camera_usage");
  lines.push("        @StringRes val biometricUsage: Int = R.string.perm_biometric_usage");
  lines.push("        @StringRes val photoLibraryAddUsage: Int = R.string.perm_photo_library_add_usage");
  lines.push("    }");
  lines.push("}");
  return lines.join("\n") + "\n";
}

export function wanted(root = REPO_ROOT) {
  const { stringEntries, pluralEntries } = loadEntries(root);
  const files = new Map();
  files.set(EN_XML_REL, renderStringsXml(stringEntries, pluralEntries, "en"));
  files.set(ZH_XML_REL, renderStringsXml(stringEntries, pluralEntries, "zh-rCN"));
  files.set(KT_CATALOG_REL, renderKotlinCatalog(stringEntries, pluralEntries));
  return { files, stringCount: stringEntries.length, pluralCount: pluralEntries.length };
}

export function checkAndroidStrings(root = REPO_ROOT) {
  const { files } = wanted(root);
  const errors = [];
  for (const [rel, text] of files) {
    const full = path.join(root, rel);
    if (!existsSync(full) || readFileSync(full, "utf8") !== text) {
      errors.push(`${rel} is stale`);
    }
  }
  return errors.length
    ? [...errors, "run `node android/tools/sync-strings-from-xcstrings.mjs` after changing iOS .xcstrings"]
    : [];
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  if (process.argv.includes("--check")) {
    const errors = checkAndroidStrings();
    for (const error of errors) console.error(error);
    process.exit(errors.length ? 1 : 0);
  }
  const { files, stringCount, pluralCount } = wanted();
  for (const [rel, text] of files) {
    const full = path.join(REPO_ROOT, rel);
    mkdirSync(path.dirname(full), { recursive: true });
    writeFileSync(full, text, "utf8");
  }
  console.log(
    `wrote ${stringCount} strings and ${pluralCount} plurals across ${files.size} files (${EN_XML_REL}, ${ZH_XML_REL}, ${KT_CATALOG_REL})`
  );
}
