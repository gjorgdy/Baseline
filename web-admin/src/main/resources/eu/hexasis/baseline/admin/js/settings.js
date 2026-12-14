const settingsForm = document.querySelector("#central-settings-form");
const settingsStatus = document.querySelector("#central-settings-status");
const tokenStatus = document.querySelector("#discord-token-status");

async function loadSettings() {
  if (!settingsForm) return;
  settingsStatus.textContent = "Loading central server settings…";
  try {
    const response = await fetch("/api/settings", { headers: { Accept: "application/json" } });
    const settings = await response.json();
    if (!response.ok) throw new Error(settings.error || "Settings could not be loaded");
    settingsForm.elements.namedItem("discordEnabled").value = String(settings.discordEnabled);
    settingsForm.elements.namedItem("discordToken").value = "";
    settingsForm.elements.namedItem("clearDiscordToken").value = "false";
    settingsForm.elements.namedItem("discordGuildId").value = settings.discordGuildId || "";
    settingsForm.elements.namedItem("discordAdminUserIds").value = settings.discordAdminUserIds || "";
    settingsForm.elements.namedItem("discordLogChannelId").value = settings.discordLogChannelId || "";
    settingsForm.elements.namedItem("discordStatusCategoryId").value = settings.discordStatusCategoryId || "";
    settingsForm.elements.namedItem("websocketPath").value = settings.websocketPath || "/baseline";
    tokenStatus.textContent = settings.discordTokenConfigured
      ? "A bot token is saved. Enter a new value only to replace it."
      : "No bot token is saved.";
    settingsStatus.textContent = "Settings loaded. The bot token is never displayed.";
  } catch (error) {
    settingsStatus.textContent = error.message;
  }
}

export function initializeSettings() {
  document.querySelector('[data-view-target="settings"]')?.addEventListener("click", loadSettings);
  document.addEventListener("baseline-admin-action-completed", event => {
    if (event.detail?.action === "central.settings.save") loadSettings();
  });
}