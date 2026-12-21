import { isViewerMode } from "./viewer-mode.js";
import { notifyRequestFailure } from "./dom.js";

async function loadSettings() {
  if (isViewerMode()) return;
  document.dispatchEvent(new CustomEvent("baseline-admin-settings-state", {
    detail: { settings: null, status: "Loading settings…" }
  }));
  try {
    const response = await fetch("/api/settings", { headers: { Accept: "application/json" } });
    const settings = await response.json();
    if (!response.ok) throw new Error(settings.error || "Settings could not be loaded");
    document.dispatchEvent(new CustomEvent("baseline-admin-settings-state", {
      detail: { settings, status: "" }
    }));
  } catch (error) {
    const status = notifyRequestFailure(error, "Settings are unavailable. Check your connection and try again.");
    document.dispatchEvent(new CustomEvent("baseline-admin-settings-state", {
      detail: { settings: null, status }
    }));
  }
}

async function loadDiscordDiagnostics() {
  document.dispatchEvent(new CustomEvent("baseline-admin-discord-status-state", {
    detail: { diagnostics: [], deliveries: [], status: "Loading Discord delivery history…" }
  }));
  try {
    const [diagnosticsResponse, deliveriesResponse] = await Promise.all([
      fetch("/api/discord-diagnostics", { headers: { Accept: "application/json" } }),
      fetch("/api/discord-deliveries", { headers: { Accept: "application/json" } })
    ]);
    const [diagnostics, deliveries] = await Promise.all([
      diagnosticsResponse.json(), deliveriesResponse.json()
    ]);
    if (!diagnosticsResponse.ok) throw new Error(diagnostics.error || "Discord diagnostics could not be loaded");
    if (!deliveriesResponse.ok) throw new Error(deliveries.error || "Webhook delivery history could not be loaded");
    document.dispatchEvent(new CustomEvent("baseline-admin-discord-status-state", {
      detail: { diagnostics, deliveries,
        status: `Showing ${deliveries.length} recent delivery record${deliveries.length === 1 ? "" : "s"}.` }
    }));
  } catch (error) {
    const status = notifyRequestFailure(error,
      "Discord delivery history is unavailable. Check your connection and try again.");
    document.dispatchEvent(new CustomEvent("baseline-admin-discord-status-state", {
      detail: { diagnostics: [], deliveries: [], status }
    }));
  }
}

export function initializeSettings() {
  document.addEventListener("baseline-admin-view-changed", event => {
    if (event.detail?.viewName === "settings") loadSettings();
    if (event.detail?.viewName === "status") loadDiscordDiagnostics();
  });
  document.addEventListener("baseline-admin-refresh-discord-status", loadDiscordDiagnostics);
  window.addEventListener("viewer-mode-changed", event => {
    if (!event.detail.enabled && window.location.pathname === "/settings") loadSettings();
  });
  document.addEventListener("baseline-admin-action-completed", event => {
    const action = event.detail?.action;
    if (!["central.settings.save", "discord.settings.save"].includes(action)) return;
    if (!event.detail.succeeded) {
      loadSettings();
      return;
    }
    document.dispatchEvent(new CustomEvent("baseline-admin-settings-saved", {
      detail: { action, message: "Settings saved. Central Server is restarting to apply changes." }
    }));
  });
}