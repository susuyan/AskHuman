import test from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import os from "node:os";
import path from "node:path";
import {
  buildAndroidUpdateManifest,
  compareBuildToolsVersions,
  DEFAULT_RELEASE_REPO,
  deriveVersionCode,
  formatSha256Line,
  parseArgs,
  readVersionCode,
  readVersionName,
  resolveSigningState,
  writeAndroidUpdateManifest,
} from "./build-android-release.mjs";

test("parseArgs parses all supported flags and rejects unknown options", () => {
  assert.deepEqual(parseArgs([]), {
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
  });

  assert.deepEqual(parseArgs(["--skip-tests", "--unsigned", "--aab", "--out", "dist/out"]), {
    help: false,
    skipTests: true,
    unsigned: true,
    aab: true,
    install: false,
    manifestOnly: false,
    apkPath: null,
    notesFile: null,
    repoSlug: DEFAULT_RELEASE_REPO,
    outDir: "dist/out",
  });

  assert.deepEqual(
    parseArgs([
      "--install",
      "--manifest-only",
      "--apk",
      "release-assets/AskHuman.apk",
      "--notes-file=changelog.md",
      "--repo",
      "ExampleOrg/SampleApp",
      "--out=custom/dir",
      "-h",
    ]),
    {
      help: true,
      skipTests: false,
      unsigned: false,
      aab: false,
      install: true,
      manifestOnly: true,
      apkPath: "release-assets/AskHuman.apk",
      notesFile: "changelog.md",
      repoSlug: "ExampleOrg/SampleApp",
      outDir: "custom/dir",
    }
  );

  assert.throws(() => parseArgs(["--out"]), /--out requires a directory path/);
  assert.throws(() => parseArgs(["--apk"]), /--apk requires an APK file path/);
  assert.throws(() => parseArgs(["--notes-file"]), /--notes-file requires a file path/);
  assert.throws(() => parseArgs(["--repo"]), /--repo requires an owner\/repo slug/);
  assert.throws(() => parseArgs(["--bogus"]), /Unknown argument: --bogus/);
});

test("resolveSigningState enforces explicit --unsigned or complete 4-var signing config", () => {
  assert.throws(() => resolveSigningState({}), /Release signing environment variables are not set/);

  assert.throws(
    () => resolveSigningState({ ASKHUMAN_ANDROID_KEYSTORE_FILE: "/tmp/nonexistent.jks" }),
    /Incomplete release signing configuration; missing: ASKHUMAN_ANDROID_KEYSTORE_PASSWORD, ASKHUMAN_ANDROID_KEY_ALIAS, ASKHUMAN_ANDROID_KEY_PASSWORD/
  );

  assert.deepEqual(resolveSigningState({}, { unsigned: true }), {
    signed: false,
    keystoreFile: null,
  });

  assert.throws(
    () => resolveSigningState({}, { unsigned: true, install: true }),
    /--install requires a signed release APK/
  );

  const tmpDir = mkdtempSync(path.join(os.tmpdir(), "ah-android-sign-test-"));
  try {
    const ksPath = path.join(tmpDir, "dummy.keystore");
    writeFileSync(ksPath, "synthetic-test-placeholder");
    const env = {
      ASKHUMAN_ANDROID_KEYSTORE_FILE: ksPath,
      ASKHUMAN_ANDROID_KEYSTORE_PASSWORD: "test-store-password",
      ASKHUMAN_ANDROID_KEY_ALIAS: "test-alias",
      ASKHUMAN_ANDROID_KEY_PASSWORD: "test-key-password",
    };
    const resolved = resolveSigningState(env);
    assert.equal(resolved.signed, true);
    assert.equal(resolved.keystoreFile, path.resolve(ksPath));

    assert.throws(
      () => resolveSigningState({ ...env, ASKHUMAN_ANDROID_KEYSTORE_FILE: path.join(tmpDir, "missing.keystore") }),
      /does not exist/
    );
  } finally {
    rmSync(tmpDir, { recursive: true, force: true });
  }
});

test("readVersionName prefers env override and falls back to package.json", () => {
  const pkgVersion = readVersionName({});
  assert.match(pkgVersion, /^\d+\.\d+\.\d+/);
  assert.equal(readVersionName({ ASKHUMAN_ANDROID_VERSION_NAME: "9.8.7-rc.1" }), "9.8.7-rc.1");
});

test("compareBuildToolsVersions orders higher versions and stable releases first", () => {
  const sorted = ["34.0.0", "36.0.0-rc1", "35.0.0", "36.0.0", "33.0.1"].sort((a, b) =>
    compareBuildToolsVersions(b, a)
  );
  assert.deepEqual(sorted, ["36.0.0", "36.0.0-rc1", "35.0.0", "34.0.0", "33.0.1"]);
});

test("formatSha256Line matches standard sha256sum two-space format", () => {
  assert.equal(
    formatSha256Line("0".repeat(64), "AskHuman-0.22.1-android.apk"),
    `${"0".repeat(64)}  AskHuman-0.22.1-android.apk\n`
  );
});

test("deriveVersionCode and readVersionCode match Gradle formula and validate overrides", () => {
  assert.equal(deriveVersionCode("0.22.1"), 2201);
  assert.equal(deriveVersionCode("1.4.2-rc.1"), 10402);
  assert.equal(deriveVersionCode("0.0.0"), 1);
  assert.equal(deriveVersionCode("invalid"), 1);

  assert.equal(readVersionCode({}, "0.23.5"), 2305);
  assert.equal(readVersionCode({ ASKHUMAN_ANDROID_VERSION_CODE: "99001" }, "0.23.5"), 99001);
  assert.throws(
    () => readVersionCode({ ASKHUMAN_ANDROID_VERSION_CODE: "0" }, "0.23.5"),
    /positive integer/
  );
  assert.throws(
    () => readVersionCode({ ASKHUMAN_ANDROID_VERSION_CODE: "abc" }, "0.23.5"),
    /positive integer/
  );
});

test("buildAndroidUpdateManifest and writeAndroidUpdateManifest emit valid schemaVersion 1 JSON", () => {
  const manifest = buildAndroidUpdateManifest({
    versionName: "0.23.0",
    versionCode: 2300,
    apkFileName: "AskHuman-0.23.0-android.apk",
    sha256: "A".repeat(64),
    sizeBytes: 12345678,
    notes: "  - Added in-app updates\n",
    publishedAt: "2026-12-26T12:00:00Z",
  });
  assert.deepEqual(manifest, {
    schemaVersion: 1,
    versionName: "0.23.0",
    versionCode: 2300,
    minSdk: 26,
    apkFileName: "AskHuman-0.23.0-android.apk",
    apkUrl: "https://github.com/susuyan/AskHuman/releases/download/v0.23.0/AskHuman-0.23.0-android.apk",
    sha256: "a".repeat(64),
    sizeBytes: 12345678,
    notes: "- Added in-app updates",
    publishedAt: "2026-12-26T12:00:00Z",
  });

  const tmpDir = mkdtempSync(path.join(os.tmpdir(), "ah-android-manifest-test-"));
  try {
    const apkPath = path.join(tmpDir, "AskHuman-0.23.0-android.apk");
    const notesPath = path.join(tmpDir, "changelog.md");
    const outPath = path.join(tmpDir, "android-latest.json");
    writeFileSync(apkPath, "synthetic-apk-payload");
    writeFileSync(notesPath, "## What's New\n- Auto update\n");

    const written = writeAndroidUpdateManifest({
      apkPath,
      manifestOutPath: outPath,
      versionName: "0.23.0",
      versionCode: 2300,
      notesFile: notesPath,
      publishedAt: "2026-12-26T12:00:00Z",
    });
    const parsed = JSON.parse(readFileSync(outPath, "utf8"));
    assert.deepEqual(parsed, written);
    assert.match(parsed.sha256, /^[0-9a-f]{64}$/);
    assert.equal(parsed.notes, "## What's New\n- Auto update");
  } finally {
    rmSync(tmpDir, { recursive: true, force: true });
  }
});
