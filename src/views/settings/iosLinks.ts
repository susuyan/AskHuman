// Addresses the mobile app card points at (docs/specs/ios-setup-experience.md §3.1, §5).

const REPO_WIKI = "https://github.com/susuyan/AskHuman/blob/main/docs/wiki";

/**
 * The page that gets an iPhone into the TestFlight beta (docs/specs/ios-open-access.md OA13): it
 * carries the invitation link, so the address printed here never has to change when the link does.
 */
export const IOS_JOIN_URL = "https://naituw.github.io/AskHuman/";

/** Android releases attach the APK here. Keep in sync with ANDROID_DOWNLOAD_URL in ios_guide.rs. */
export const ANDROID_DOWNLOAD_URL = "https://github.com/susuyan/AskHuman/releases/latest";
/** Alias used by upstream setup copy; this fork publishes APKs from its own releases. */
export const ANDROID_APK_URL = ANDROID_DOWNLOAD_URL;

/** The multi-device setup guide in the reader's language. */
export function iosSetupGuideUrl(zh: boolean): string {
  return `${REPO_WIKI}/${zh ? "ios-setup.md" : "ios-setup.en.md"}`;
}
