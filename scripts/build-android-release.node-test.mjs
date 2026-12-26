import test from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import os from "node:os";
import path from "node:path";
import {
  compareBuildToolsVersions,
  formatSha256Line,
  parseArgs,
  readVersionName,
  resolveSigningState,
} from "./build-android-release.mjs";

test("parseArgs parses all supported flags and rejects unknown options", () => {
  assert.deepEqual(parseArgs([]), {
    help: false,
    skipTests: false,
    unsigned: false,
    aab: false,
    install: false,
    outDir: null,
  });

  assert.deepEqual(parseArgs(["--skip-tests", "--unsigned", "--aab", "--out", "dist/out"]), {
    help: false,
    skipTests: true,
    unsigned: true,
    aab: true,
    install: false,
    outDir: "dist/out",
  });

  assert.deepEqual(parseArgs(["--install", "--out=custom/dir", "-h"]), {
    help: true,
    skipTests: false,
    unsigned: false,
    aab: false,
    install: true,
    outDir: "custom/dir",
  });

  assert.throws(() => parseArgs(["--out"]), /--out requires a directory path/);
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
