const themeSelectElement = document.querySelector("#theme-select");
const themeStylesheetElement = document.querySelector("#theme-stylesheet");
const themeCookieName = "baseline-admin-theme";
const defaultTheme = "clean-dark";
const supportedThemes = new Set([defaultTheme, "blade-runner", "minecraft", "cyberpunk-2077", "nineties", "clean", "liquid-ass", "future-aero", "ice-cubes", "amoled", "hytale"]);

function setTheme(theme, persist = false) {
  const selectedTheme = supportedThemes.has(theme) ? theme : defaultTheme;
  themeStylesheetElement.href = `/themes/${selectedTheme}.css`;
  themeSelectElement.value = selectedTheme;
  if (!persist) return;
  try {
    document.cookie = `${themeCookieName}=${encodeURIComponent(selectedTheme)}; Max-Age=31536000; Path=/; SameSite=Lax`;
  } catch {
    // The selected theme remains active for this page even when storage is unavailable.
  }
}

export function initializeTheme() {
  let selectedTheme = defaultTheme;
  try {
    const cookiePrefix = `${themeCookieName}=`;
    const savedThemeCookie = document.cookie.split(";").map(cookie => cookie.trim())
      .find(cookie => cookie.startsWith(cookiePrefix));
    if (savedThemeCookie) {
      const savedTheme = decodeURIComponent(savedThemeCookie.substring(cookiePrefix.length));
      if (supportedThemes.has(savedTheme)) selectedTheme = savedTheme;
    }
  } catch {
    selectedTheme = defaultTheme;
  }
  setTheme(selectedTheme);
  themeSelectElement.addEventListener("change", () => setTheme(themeSelectElement.value, true));
}