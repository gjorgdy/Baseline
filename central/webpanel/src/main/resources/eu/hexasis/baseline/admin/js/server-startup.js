const STARTUP_TIME_STORAGE_KEY = "baseline-central-startup-time";

export function reloadForNewServerStartup(startupTime, storage = null, reloadPage = () => window.location.reload()) {
  const receivedStartupTime = Number(startupTime);
  if (!Number.isSafeInteger(receivedStartupTime) || receivedStartupTime <= 0) return false;

  try {
    const startupTimeStorage = storage ?? window.localStorage;
    const cachedStartupTime = Number(startupTimeStorage.getItem(STARTUP_TIME_STORAGE_KEY));
    const hasCachedStartupTime = Number.isSafeInteger(cachedStartupTime) && cachedStartupTime > 0;
    if (hasCachedStartupTime && receivedStartupTime <= cachedStartupTime) return false;

    startupTimeStorage.setItem(STARTUP_TIME_STORAGE_KEY, String(receivedStartupTime));
    if (hasCachedStartupTime) {
      reloadPage();
      return true;
    }
  } catch {
    return false;
  }
  return false;
}