#!/usr/bin/env node
// Build, verify, and package an Android release APK (and optional AAB) for AskHuman.
//
// Usage:
//   node scripts/build-android-release.mjs [options]
//
// Options:
//   --help, -h       Show usage information
//   --skip-tests     Skip Gradle JVM and Robolectric unit tests
//   --unsigned       Allow building an unsigned release APK when signing env vars are absent
//   --aab            Also build and package the Android App Bundle (.aab)
//   --out <dir>      Output directory (default: android/build/release)
//   --notes-file <f> Optional Markdown/text release notes embedded into android-latest.json
//   --repo <o/r>     GitHub repository slug for apkUrl (default: susuyan/AskHuman)
//   --manifest-only  Emit android-latest.json for an existing APK without invoking Gradle
//   --apk <path>     APK path used with --manifest-only
//   --install        Install the signed release APK to a connected device via adb install -r

import { execFileSync } from "node:child_process";
import { createHash } from "node:crypto";
import { copyFileSync, existsSync, mkdirSync, readdirSync, readFileSync, statSync, writeFileSync } from "node:fs";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

const HERE = path.dirname(fileURLToPath(import.meta.url));
export const REPO_ROOT = path.resolve(HERE, "..");

export const SIGNING_ENV_VARS = [
  "ASKHUMAN_ANDROID_KEYSTORE_FILE",
  "ASKHUMAN_ANDROID_KEYSTORE_PASSWORD",
  "ASKHUMAN_ANDROID_KEY_ALIAS",
  "ASKHUMAN_ANDROID_KEY_PASSWORD",
];

export const ANDROID_MIN_SDK = 26;
export const DEFAULT_RELEASE_REPO = "susuyan/AskHuman";
export const UPDATE_MANIFEST_FILENAME = "android-latest.json";

const SSOT_CHECKS = [
  "scripts/gen-session-mark-vocab-kotlin.mjs",
  "android/tools/make-mark-icons.mjs",
  "android/tools/sync-strings-from-xcstrings.mjs",
];

export const HELP_TEXT = `Usage: node scripts/build-android-release.mjs [options]

Build, verify, and package an AskHuman Android release APK (and optional AAB).

Options:
  --help, -h       Show this help message and exit
  --skip-tests     Skip Gradle :core-* JVM and Android debug unit tests
  --unsigned       Explicitly allow an unsigned release build (ignores signing env vars)
  --aab            Also run bundleRelease and emit AskHuman-<version>-android[-unsigned].aab
  --out <dir>      Output directory (default: android/build/release)
  --notes-file <f> Optional Markdown/text release notes embedded into android-latest.json
  --repo <o/r>     GitHub repository slug for apkUrl (default: susuyan/AskHuman)
  --manifest-only  Emit android-latest.json for an existing --apk without running Gradle
  --apk <path>     APK file path (required with --manifest-only)
  --install        Install the signed release APK on a connected device via adb install -r

Signing environment variables (all 4 required unless --unsigned is passed):
  ASKHUMAN_ANDROID_KEYSTORE_FILE
  ASKHUMAN_ANDROID_KEYSTORE_PASSWORD
  ASKHUMAN_ANDROID_KEY_ALIAS
  ASKHUMAN_ANDROID_KEY_PASSWORD

Optional version overrides (default: version from package.json):
  ASKHUMAN_ANDROID_VERSION_NAME
  ASKHUMAN_ANDROID_VERSION_CODE
`;

export function parseArgs(argv) {
  const options = {
    help: false,
    skipTests: false,
    unsigned: false,
    aab: false,
    install: false,
    manifestOnly: false,
    apkPath: null,
    notesFile: null,
    repoSlug: DEFAULT_RELEASE_REPO,
    outDir: null,
  };

  for (let i = 0; i < argv.length; i += 1) {
    const arg = argv[i];
    if (arg === "--help" || arg === "-h") {
      options.help = true;
    } else if (arg === "--skip-tests") {
      options.skipTests = true;
    } else if (arg === "--unsigned") {
      options.unsigned = true;
    } else if (arg === "--aab") {
      options.aab = true;
    } else if (arg === "--install") {
      options.install = true;
    } else if (arg === "--manifest-only") {
      options.manifestOnly = true;
    } else if (arg === "--apk") {
      const next = argv[i + 1];
      if (!next || next.startsWith("-")) {
        throw new Error("--apk requires an APK file path");
      }
      options.apkPath = next;
      i += 1;
    } else if (arg.startsWith("--apk=")) {
      const val = arg.slice("--apk=".length).trim();
      if (!val) {
        throw new Error("--apk requires a non-empty APK file path");
      }
      options.apkPath = val;
    } else if (arg === "--notes-file") {
      const next = argv[i + 1];
      if (!next || next.startsWith("-")) {
        throw new Error("--notes-file requires a file path");
      }
      options.notesFile = next;
      i += 1;
    } else if (arg.startsWith("--notes-file=")) {
      const val = arg.slice("--notes-file=".length).trim();
      if (!val) {
        throw new Error("--notes-file requires a non-empty file path");
      }
      options.notesFile = val;
    } else if (arg === "--repo") {
      const next = argv[i + 1];
      if (!next || next.startsWith("-")) {
        throw new Error("--repo requires an owner/repo slug");
      }
      options.repoSlug = next;
      i += 1;
    } else if (arg.startsWith("--repo=")) {
      const val = arg.slice("--repo=".length).trim();
      if (!val) {
        throw new Error("--repo requires a non-empty owner/repo slug");
      }
      options.repoSlug = val;
    } else if (arg === "--out") {
      const next = argv[i + 1];
      if (!next || next.startsWith("-")) {
        throw new Error("--out requires a directory path");
      }
      options.outDir = next;
      i += 1;
    } else if (arg.startsWith("--out=")) {
      const val = arg.slice("--out=".length).trim();
      if (!val) {
        throw new Error("--out requires a non-empty directory path");
      }
      options.outDir = val;
    } else {
      throw new Error(`Unknown argument: ${arg}`);
    }
  }

  return options;
}

export function deriveVersionCode(versionName) {
  const match = /^(\d+)\.(\d+)\.(\d+)/.exec(String(versionName || "").trim());
  if (!match) return 1;
  const major = Number.parseInt(match[1], 10);
  const minor = Number.parseInt(match[2], 10);
  const patch = Number.parseInt(match[3], 10);
  if (!Number.isFinite(major) || !Number.isFinite(minor) || !Number.isFinite(patch)) return 1;
  return Math.max(1, major * 10000 + minor * 100 + patch);
}

export function readVersionCode(env = process.env, versionName = readVersionName(env, REPO_ROOT)) {
  const override = String(env.ASKHUMAN_ANDROID_VERSION_CODE || "").trim();
  if (override) {
    if (!/^\d+$/.test(override)) {
      throw new Error(`ASKHUMAN_ANDROID_VERSION_CODE must be a positive integer, got '${override}'`);
    }
    const parsed = Number.parseInt(override, 10);
    if (!Number.isSafeInteger(parsed) || parsed <= 0) {
      throw new Error(`ASKHUMAN_ANDROID_VERSION_CODE must be a positive integer, got '${override}'`);
    }
    return parsed;
  }
  return deriveVersionCode(versionName);
}

export function buildAndroidUpdateManifest({
  versionName,
  versionCode,
  apkFileName,
  sha256,
  sizeBytes,
  minSdk = ANDROID_MIN_SDK,
  repoSlug = DEFAULT_RELEASE_REPO,
  notes = "",
  publishedAt = new Date().toISOString(),
}) {
  const cleanVersion = String(versionName || "").trim();
  if (!cleanVersion) throw new Error("versionName must be non-empty");
  if (!Number.isSafeInteger(versionCode) || versionCode <= 0) {
    throw new Error(`versionCode must be a positive integer, got ${versionCode}`);
  }
  const cleanFileName = String(apkFileName || "").trim();
  if (!cleanFileName || cleanFileName.includes("/") || cleanFileName.includes("\\")) {
    throw new Error(`apkFileName must be a plain filename, got '${apkFileName}'`);
  }
  const cleanSha = String(sha256 || "").trim().toLowerCase();
  if (!/^[0-9a-f]{64}$/.test(cleanSha)) {
    throw new Error("sha256 must be a 64-character hex digest");
  }
  if (!Number.isSafeInteger(sizeBytes) || sizeBytes <= 0) {
    throw new Error(`sizeBytes must be a positive integer, got ${sizeBytes}`);
  }
  const cleanRepo = String(repoSlug || "").trim();
  if (!/^[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+$/.test(cleanRepo)) {
    throw new Error(`repoSlug must be owner/repo, got '${repoSlug}'`);
  }

  const tag = cleanVersion.startsWith("v") ? cleanVersion : `v${cleanVersion}`;
  return {
    schemaVersion: 1,
    versionName: cleanVersion,
    versionCode,
    minSdk,
    apkFileName: cleanFileName,
    apkUrl: `https://github.com/${cleanRepo}/releases/download/${encodeURIComponent(tag)}/${encodeURIComponent(cleanFileName)}`,
    sha256: cleanSha,
    sizeBytes,
    notes: String(notes || "").trim(),
    publishedAt: String(publishedAt || new Date().toISOString()),
  };
}

export function writeAndroidUpdateManifest({
  apkPath,
  manifestOutPath,
  versionName,
  versionCode,
  notesFile = null,
  repoSlug = DEFAULT_RELEASE_REPO,
  publishedAt = new Date().toISOString(),
}) {
  if (!existsSync(apkPath) || !statSync(apkPath).isFile()) {
    throw new Error(`APK file not found: ${apkPath}`);
  }
  const notes = notesFile ? readFileSync(notesFile, "utf8") : "";
  const manifest = buildAndroidUpdateManifest({
    versionName,
    versionCode,
    apkFileName: path.basename(apkPath),
    sha256: sha256File(apkPath),
    sizeBytes: statSync(apkPath).size,
    repoSlug,
    notes,
    publishedAt,
  });
  mkdirSync(path.dirname(manifestOutPath), { recursive: true });
  writeFileSync(manifestOutPath, `${JSON.stringify(manifest, null, 2)}\n`, "utf8");
  return manifest;
}

export function readVersionName(env = process.env, root = REPO_ROOT) {
  const override = String(env.ASKHUMAN_ANDROID_VERSION_NAME || "").trim();
  if (override) return override;
  const pkgPath = path.join(root, "package.json");
  const pkg = JSON.parse(readFileSync(pkgPath, "utf8"));
  const version = String(pkg.version || "").trim();
  if (!version) {
    throw new Error(`Could not read version from ${pkgPath}`);
  }
  return version;
}

export function resolveSigningState(env = process.env, { unsigned = false, install = false } = {}) {
  if (unsigned) {
    if (install) {
      throw new Error(
        "--install requires a signed release APK; omit --unsigned and set signing environment variables"
      );
    }
    return { signed: false, keystoreFile: null };
  }

  const present = [];
  const missing = [];
  for (const name of SIGNING_ENV_VARS) {
    const val = String(env[name] || "").trim();
    if (val) {
      present.push(name);
    } else {
      missing.push(name);
    }
  }

  if (present.length === 0) {
    throw new Error(
      `Release signing environment variables are not set (${SIGNING_ENV_VARS.join(", ")}). ` +
        "Set all 4 variables for a signed release build, or pass --unsigned explicitly."
    );
  }

  if (missing.length > 0) {
    throw new Error(`Incomplete release signing configuration; missing: ${missing.join(", ")}`);
  }

  const keystoreFile = path.resolve(String(env.ASKHUMAN_ANDROID_KEYSTORE_FILE).trim());
  if (!existsSync(keystoreFile) || !statSync(keystoreFile).isFile()) {
    throw new Error(`ASKHUMAN_ANDROID_KEYSTORE_FILE does not exist or is not a file: ${keystoreFile}`);
  }

  return { signed: true, keystoreFile };
}

export function compareBuildToolsVersions(a, b) {
  const parse = (v) => {
    const [core, suffix = ""] = String(v).split("-", 2);
    const nums = core.split(".").map((n) => Number.parseInt(n, 10) || 0);
    return { nums, suffix };
  };
  const pa = parse(a);
  const pb = parse(b);
  const len = Math.max(pa.nums.length, pb.nums.length);
  for (let i = 0; i < len; i += 1) {
    const diff = (pa.nums[i] || 0) - (pb.nums[i] || 0);
    if (diff !== 0) return diff;
  }
  // Stable releases sort ahead of pre-release suffixes (e.g., 36.0.0 > 36.0.0-rc1).
  if (!pa.suffix && pb.suffix) return 1;
  if (pa.suffix && !pb.suffix) return -1;
  return pa.suffix.localeCompare(pb.suffix);
}

function parseLocalPropertiesSdkDir(root) {
  const localProps = path.join(root, "android", "local.properties");
  if (!existsSync(localProps)) return null;
  const content = readFileSync(localProps, "utf8");
  for (const rawLine of content.split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line || line.startsWith("#") || line.startsWith("!")) continue;
    const match = /^sdk\.dir\s*[=:]\s*(.+)$/.exec(line);
    if (!match) continue;
    // Unescape Java .properties backslashes (e.g., C\:\\Android\\Sdk or escaped spaces).
    const unescaped = match[1].trim().replace(/\\([:\\= ])/g, "$1").replace(/\\\\/g, "\\");
    if (unescaped && existsSync(unescaped)) return unescaped;
  }
  return null;
}

export function resolveAndroidSdkDir(env = process.env, root = REPO_ROOT, platform = process.platform) {
  const candidates = [
    env.ANDROID_HOME,
    env.ANDROID_SDK_ROOT,
    parseLocalPropertiesSdkDir(root),
  ];

  if (platform === "darwin") {
    candidates.push(path.join(os.homedir(), "Library", "Android", "sdk"));
  } else if (platform === "win32") {
    if (env.LOCALAPPDATA) {
      candidates.push(path.join(env.LOCALAPPDATA, "Android", "Sdk"));
    }
  } else {
    candidates.push(path.join(os.homedir(), "Android", "Sdk"));
    candidates.push("/usr/local/lib/android/sdk");
  }

  for (const dir of candidates) {
    if (dir && existsSync(dir)) return dir;
  }
  return null;
}

function findExecutableOnPath(name, env = process.env, platform = process.platform) {
  const pathVal = env.PATH || "";
  const sep = platform === "win32" ? ";" : ":";
  const exts = platform === "win32" ? [".bat", ".cmd", ".exe", ""] : [""];
  for (const dir of pathVal.split(sep)) {
    if (!dir) continue;
    for (const ext of exts) {
      const candidate = path.join(dir, `${name}${ext}`);
      if (existsSync(candidate) && statSync(candidate).isFile()) {
        return candidate;
      }
    }
  }
  return null;
}

export function findApksigner({ env = process.env, root = REPO_ROOT, platform = process.platform } = {}) {
  const sdkDir = resolveAndroidSdkDir(env, root, platform);
  const exeName = platform === "win32" ? "apksigner.bat" : "apksigner";

  if (sdkDir) {
    const buildToolsDir = path.join(sdkDir, "build-tools");
    if (existsSync(buildToolsDir)) {
      const versions = readdirSync(buildToolsDir, { withFileTypes: true })
        .filter((d) => d.isDirectory())
        .map((d) => d.name)
        .sort((a, b) => compareBuildToolsVersions(b, a));
      for (const ver of versions) {
        const candidate = path.join(buildToolsDir, ver, exeName);
        if (existsSync(candidate) && statSync(candidate).isFile()) {
          return candidate;
        }
      }
    }
  }

  return findExecutableOnPath("apksigner", env, platform);
}

export function findAdb({ env = process.env, root = REPO_ROOT, platform = process.platform } = {}) {
  const fromPath = findExecutableOnPath("adb", env, platform);
  if (fromPath) return fromPath;

  const sdkDir = resolveAndroidSdkDir(env, root, platform);
  if (sdkDir) {
    const exeName = platform === "win32" ? "adb.exe" : "adb";
    const candidate = path.join(sdkDir, "platform-tools", exeName);
    if (existsSync(candidate) && statSync(candidate).isFile()) {
      return candidate;
    }
  }
  return null;
}

function resolveChildEnv(baseEnv, signing, options = {}) {
  const env = { ...baseEnv };
  if (options.repo) {
    env.ASKHUMAN_ANDROID_UPDATE_REPO = options.repo;
  }
  if (signing.signed) {
    env.ASKHUMAN_ANDROID_KEYSTORE_FILE = signing.keystoreFile;
  } else {
    for (const key of SIGNING_ENV_VARS) {
      delete env[key];
    }
  }

  if (!String(env.JAVA_HOME || "").trim() && process.platform === "darwin") {
    const studioJbr = "/Applications/Android Studio.app/Contents/jbr/Contents/Home";
    if (existsSync(path.join(studioJbr, "bin", "java"))) {
      env.JAVA_HOME = studioJbr;
      env.PATH = `${path.join(studioJbr, "bin")}:${env.PATH || ""}`;
    }
  }
  return env;
}

export function sha256File(filePath) {
  const hash = createHash("sha256");
  hash.update(readFileSync(filePath));
  return hash.digest("hex");
}

export function formatSha256Line(digestHex, filename) {
  return `${digestHex}  ${filename}\n`;
}

function formatSize(bytes) {
  const mib = (bytes / (1024 * 1024)).toFixed(2);
  return `${mib} MiB (${bytes.toLocaleString("en-US")} bytes)`;
}

function runStep(title, cmd, args, { cwd = REPO_ROOT, env = process.env } = {}) {
  console.log(`\n==> ${title}`);
  execFileSync(cmd, args, { cwd, env, stdio: "inherit" });
}

function packageArtifact(srcPath, destPath) {
  if (!existsSync(srcPath)) {
    throw new Error(`Expected Gradle output not found: ${srcPath}`);
  }
  copyFileSync(srcPath, destPath);
  const digest = sha256File(destPath);
  const shaPath = `${destPath}.sha256`;
  writeFileSync(shaPath, formatSha256Line(digest, path.basename(destPath)), "utf8");
  return {
    path: destPath,
    shaPath,
    digest,
    bytes: statSync(destPath).size,
  };
}

function main() {
  let options;
  try {
    options = parseArgs(process.argv.slice(2));
  } catch (err) {
    console.error(`Error: ${err.message}\n`);
    console.error(HELP_TEXT);
    process.exit(2);
  }

  if (options.help) {
    process.stdout.write(HELP_TEXT);
    return;
  }

  const version = readVersionName(process.env, REPO_ROOT);
  const versionCode = readVersionCode(process.env, version);

  if (options.manifestOnly) {
    if (!options.apkPath) {
      throw new Error("--manifest-only requires --apk <path>");
    }
    const resolvedApk = path.resolve(process.cwd(), options.apkPath);
    const resolvedNotes = options.notesFile ? path.resolve(process.cwd(), options.notesFile) : null;
    const targetOut = options.outDir
      ? path.resolve(process.cwd(), options.outDir)
      : path.join(path.dirname(resolvedApk), UPDATE_MANIFEST_FILENAME);
    const manifestPath = targetOut.endsWith(".json")
      ? targetOut
      : path.join(targetOut, UPDATE_MANIFEST_FILENAME);
    const manifest = writeAndroidUpdateManifest({
      apkPath: resolvedApk,
      manifestOutPath: manifestPath,
      versionName: version,
      versionCode,
      notesFile: resolvedNotes,
      repoSlug: options.repoSlug,
    });
    console.log(`Wrote Android update manifest: ${manifestPath}`);
    console.log(`  version: ${manifest.versionName} (${manifest.versionCode})`);
    console.log(`  apkUrl:  ${manifest.apkUrl}`);
    console.log(`  sha256:  ${manifest.sha256}`);
    return;
  }

  let signing;
  try {
    signing = resolveSigningState(process.env, options);
  } catch (err) {
    console.error(`Error: ${err.message}`);
    process.exit(1);
  }

  const outDir = options.outDir
    ? path.resolve(process.cwd(), options.outDir)
    : path.join(REPO_ROOT, "android", "build", "release");
  const childEnv = resolveChildEnv(process.env, signing, options);
  const gradlew = path.join(
    REPO_ROOT,
    "android",
    process.platform === "win32" ? "gradlew.bat" : "gradlew"
  );

  console.log(
    `AskHuman Android Release Build — version ${version} (${signing.signed ? "signed" : "unsigned"})`
  );

  // 1. Verify all 3 Android SSOT generators before compiling.
  for (const scriptRel of SSOT_CHECKS) {
    runStep(`SSOT check: ${scriptRel}`, process.execPath, [path.join(REPO_ROOT, scriptRel), "--check"], {
      env: childEnv,
    });
  }

  // 2. Run :core-* JVM tests and Android debug unit tests unless --skip-tests.
  if (!options.skipTests) {
    runStep(
      "Gradle unit tests (:core-* JVM + Android debug)",
      gradlew,
      ["-p", "android", "test", "testDebugUnitTest", "--max-workers=4"],
      { env: childEnv }
    );
  } else {
    console.log("\n==> Skipping Gradle unit tests (--skip-tests)");
  }

  // 3. Build R8-minified release APK (and optional Play App Bundle).
  const gradleTasks = ["assembleRelease"];
  if (options.aab) {
    gradleTasks.push("bundleRelease");
  }
  runStep(
    `Gradle release build (${gradleTasks.join(" ")})`,
    gradlew,
    ["-p", "android", ...gradleTasks, "--max-workers=4"],
    { env: childEnv }
  );

  const builtApkPath = path.join(
    REPO_ROOT,
    "android",
    "app",
    "build",
    "outputs",
    "apk",
    "release",
    signing.signed ? "app-release.apk" : "app-release-unsigned.apk"
  );
  if (!existsSync(builtApkPath)) {
    throw new Error(`Expected release APK not found: ${builtApkPath}`);
  }

  // 4. Verify APK signature with apksigner when signed.
  if (signing.signed) {
    const apksigner = findApksigner({ env: childEnv, root: REPO_ROOT });
    if (!apksigner) {
      throw new Error(
        "Could not locate apksigner in Android SDK build-tools or PATH; set ANDROID_HOME to verify signed APKs"
      );
    }
    runStep("Verify APK signature (apksigner verify)", apksigner, ["verify", "--verbose", builtApkPath], {
      env: childEnv,
    });
  }

  // 5. Copy outputs and emit SHA-256 checksums.
  mkdirSync(outDir, { recursive: true });
  const suffix = signing.signed ? "" : "-unsigned";
  const outputs = [];

  const apkOutPath = path.join(outDir, `AskHuman-${version}-android${suffix}.apk`);
  outputs.push(packageArtifact(builtApkPath, apkOutPath));

  let manifestPath = null;
  if (signing.signed) {
    const resolvedNotes = options.notesFile ? path.resolve(process.cwd(), options.notesFile) : null;
    manifestPath = path.join(outDir, UPDATE_MANIFEST_FILENAME);
    writeAndroidUpdateManifest({
      apkPath: apkOutPath,
      manifestOutPath: manifestPath,
      versionName: version,
      versionCode,
      notesFile: resolvedNotes,
      repoSlug: options.repoSlug,
    });
  }

  if (options.aab) {
    const builtAabPath = path.join(
      REPO_ROOT,
      "android",
      "app",
      "build",
      "outputs",
      "bundle",
      "release",
      "app-release.aab"
    );
    const aabOutPath = path.join(outDir, `AskHuman-${version}-android${suffix}.aab`);
    outputs.push(packageArtifact(builtAabPath, aabOutPath));
  }

  // 6. Optionally install the signed APK on a connected device.
  if (options.install) {
    const adb = findAdb({ env: childEnv, root: REPO_ROOT });
    if (!adb) {
      throw new Error("Could not locate adb in PATH or Android SDK platform-tools");
    }
    runStep("Install release APK via adb", adb, ["install", "-r", apkOutPath], { env: childEnv });
  }

  console.log("\nAndroid release artifacts ready:");
  for (const item of outputs) {
    console.log(`  - ${item.path} (${formatSize(item.bytes)})`);
    console.log(`    sha256: ${item.digest}`);
    console.log(`    checksum file: ${item.shaPath}`);
  }
  if (manifestPath) {
    console.log(`  - ${manifestPath} (in-app update manifest)`);
  }
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  try {
    main();
  } catch (err) {
    console.error(`\nError: ${err.message || err}`);
    process.exit(1);
  }
}
