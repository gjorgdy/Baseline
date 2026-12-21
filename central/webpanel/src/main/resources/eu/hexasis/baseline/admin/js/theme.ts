const themeStylesheetElement = document.querySelector("#theme-stylesheet");
const themeCookieName = "baseline-admin-theme";
const defaultTheme = "clean-dark";
const supportedThemes = new Set([defaultTheme, "blade-runner", "minecraft", "hytale", "clean", "clean-darker", "liquid-glass"]);
const renamedThemes = new Map([["amoled", "clean-darker"]]);

function setTheme(theme, persist = false) {
  const selectedTheme = supportedThemes.has(theme) ? theme : defaultTheme;
  themeStylesheetElement.href = `/themes/${selectedTheme}.css`;
  document.dispatchEvent(new CustomEvent("baseline-admin-theme-state", { detail: { theme: selectedTheme } }));
  if (!persist) return;
  try {
    document.cookie = `${themeCookieName}=${encodeURIComponent(selectedTheme)}; Max-Age=31536000; Path=/; SameSite=Lax`;
  } catch {
    // The selected theme remains active for this page even when storage is unavailable.
  }
}

export function initializeTheme() {
  let selectedTheme = defaultTheme;
  let persistRenamedTheme = false;
  try {
    const cookiePrefix = `${themeCookieName}=`;
    const savedThemeCookie = document.cookie.split(";").map(cookie => cookie.trim())
      .find(cookie => cookie.startsWith(cookiePrefix));
    if (savedThemeCookie) {
      const savedTheme = decodeURIComponent(savedThemeCookie.substring(cookiePrefix.length));
      const restoredTheme = renamedThemes.get(savedTheme) || savedTheme;
      if (supportedThemes.has(restoredTheme)) {
        selectedTheme = restoredTheme;
        persistRenamedTheme = restoredTheme !== savedTheme;
      }
    }
  } catch {
    selectedTheme = defaultTheme;
  }
  setTheme(selectedTheme, persistRenamedTheme);
  document.addEventListener("baseline-admin-theme-selected", event => setTheme(event.detail.theme, true));
}