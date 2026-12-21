import { node } from "./dom.js";
import { isViewerMode } from "./viewer-mode.js";

const discordTokenMask = "********************";
const centralSettingsForm = document.querySelector("#central-settings-form");
const discordSettingsForm = document.querySelector("#discord-settings-form");
const centralSettingsStatus = document.querySelector("#central-settings-status");
const discordSettingsStatus = document.querySelector("#discord-settings-status");
const discordEnvironmentNotice = document.querySelector("#discord-environment-notice");
const centralEnvironmentNotice = document.querySelector("#central-environment-notice");
const deliveryList = document.querySelector("#discord-deliveries");
const deliveryStatus = document.querySelector("#discord-deliveries-status");
const diagnosticsList = document.querySelector("#discord-diagnostics");
const discordEnvironmentFields = [
  ["discordEnabled", "DISCORD_ENABLED"],
  ["discordToken", "DISCORD_TOKEN"],
  ["discordGuildId", "DISCORD_GUILD_ID"],
  ["discordAdminUserIds", "DISCORD_ADMIN_USER_IDS"],
  ["discordLogChannelId", "DISCORD_LOG_CHANNEL_ID"],
  ["discordStatusCategoryId", "DISCORD_STATUS_CATEGORY_ID"]
];
const centralEnvironmentFields = [
  ["serverName", "CENTRAL_SERVER_NAME"],
  ["serverId", "CENTRAL_SERVER_ID"],
  ["websocketPath", "WEBSOCKET_PATH"],
  ["webAdminPort", "WEB_ADMIN_PORT"],
  ["websocketPort", "WEBSOCKET_PORT"],
  ["webAdminLogo", "WEB_ADMIN_LOGO"]
];

function renderCentralEnvironmentManagedFields(settings) {
  const managedVariables = [];
  for (const [fieldName, variableName] of centralEnvironmentFields) {
    const managed = settings.centralEnvironmentManaged?.[fieldName] === true;
    centralSettingsForm.elements.namedItem(fieldName).disabled = managed;
    if (managed) managedVariables.push(variableName);
  }
  centralEnvironmentNotice.textContent = managedVariables.length
    ? `The following fields are disabled because they are assigned outside the panel: ${managedVariables.join(", ")}. These values take precedence over settings saved here; edit the corresponding environment or launch arguments to change them.`
    : "Central Server settings can be managed here or assigned through CENTRAL_SERVER_NAME, CENTRAL_SERVER_ID, WEBSOCKET_PATH, WEB_ADMIN_PORT, WEBSOCKET_PORT, and WEB_ADMIN_LOGO environment variables.";
}

function renderEnvironmentManagedFields(settings) {
  const managedVariables = [];
  for (const [fieldName, variableName] of discordEnvironmentFields) {
    const managed = settings.discordEnvironmentManaged?.[fieldName] === true;
    discordSettingsForm.elements.namedItem(fieldName).disabled = managed;
    if (managed) managedVariables.push(variableName);
  }
  document.querySelector("#clear-discord-token").disabled =
    settings.discordEnvironmentManaged?.discordToken === true;
  if (managedVariables.length) {
    discordEnvironmentNotice.textContent = `The following fields are disabled because they are assigned in the environment: ${managedVariables.join(", ")}. Environment values take precedence over settings saved here; edit the corresponding values in .env to change them.`;
  } else {
    discordEnvironmentNotice.textContent = "Discord settings can be managed here or assigned through DISCORD_* environment variables.";
  }
}

async function loadSettings() {
  if (!centralSettingsForm || !discordSettingsForm || isViewerMode()) return;
  centralSettingsStatus.textContent = "Loading settings…";
  centralSettingsStatus.hidden = false;
  discordSettingsStatus.textContent = "Loading settings…";
  discordSettingsStatus.hidden = false;
  try {
    const response = await fetch("/api/settings", { headers: { Accept: "application/json" } });
    const settings = await response.json();
    if (!response.ok) throw new Error(settings.error || "Settings could not be loaded");
    discordSettingsForm.elements.namedItem("discordEnabled").value = String(settings.discordEnabled);
    const tokenInput = discordSettingsForm.elements.namedItem("discordToken");
    tokenInput.value = settings.discordTokenConfigured ? discordTokenMask : "";
    tokenInput.type = settings.discordTokenConfigured ? "text" : "password";
    discordSettingsForm.elements.namedItem("discordGuildId").value = settings.discordGuildId || "";
    discordSettingsForm.elements.namedItem("discordAdminUserIds").value = settings.discordAdminUserIds || "";
    discordSettingsForm.elements.namedItem("discordLogChannelId").value = settings.discordLogChannelId || "";
    discordSettingsForm.elements.namedItem("discordStatusCategoryId").value = settings.discordStatusCategoryId || "";
    centralSettingsForm.elements.namedItem("serverName").value = settings.serverName || "Central";
    centralSettingsForm.elements.namedItem("serverId").value = settings.serverId || "central";
    centralSettingsForm.elements.namedItem("websocketPath").value = settings.websocketPath || "/baseline";
    centralSettingsForm.elements.namedItem("webAdminPort").value = String(settings.webAdminPort || 80);
    centralSettingsForm.elements.namedItem("websocketPort").value = String(settings.websocketPort || 25579);
    centralSettingsForm.elements.namedItem("webAdminLogo").value = settings.webAdminLogo || "./assets/favicon.png";
    renderEnvironmentManagedFields(settings);
    renderCentralEnvironmentManagedFields(settings);
    document.querySelector("#discord-optional-settings").hidden = !settings.discordEnabled;
    centralSettingsStatus.textContent = "";
    centralSettingsStatus.hidden = true;
    discordSettingsStatus.textContent = "";
    discordSettingsStatus.hidden = true;
  } catch (error) {
    centralSettingsStatus.textContent = error.message;
    centralSettingsStatus.hidden = false;
    discordSettingsStatus.textContent = error.message;
    discordSettingsStatus.hidden = false;
  }
}

function renderDiagnostics(diagnostics) {
  const rows = [...diagnostics].reverse().map(diagnostic => {
    const item = node("article", "discord-diagnostic");
    const occurredAt = new Date(diagnostic.occurredAtMillis);
    const time = node("time", "muted", occurredAt.toLocaleString());
    time.dateTime = occurredAt.toISOString();
    item.append(time, node("p", "", diagnostic.message));
    return item;
  });
  diagnosticsList.replaceChildren(...(rows.length ? rows : [node("p", "empty-state", "No Discord warnings recorded.")]));
}

function renderDeliveries(deliveries) {
  const rows = deliveries.map(delivery => {
    const item = node("article", "discord-delivery");
    const heading = node("div", "discord-delivery-heading");
    heading.append(node("strong", "", `${delivery.operation} · ${delivery.channel}`));
    const status = node("span", `delivery-status delivery-status-${delivery.status}`, delivery.status);
    heading.append(status);
    const updatedAt = new Date(delivery.updatedAtMillis);
    const time = node("time", "muted", updatedAt.toLocaleString());
    time.dateTime = updatedAt.toISOString();
    const history = node("ol", "discord-delivery-history");
    for (const attempt of delivery.attemptHistory || []) history.append(node("li", "", attempt));
    item.append(heading, time, node("p", "muted", `${delivery.attemptCount} attempt(s)`), history);
    if (delivery.diagnostic) item.append(node("p", "delivery-diagnostic", delivery.diagnostic));
    return item;
  });
  deliveryList.replaceChildren(...(rows.length ? rows : [node("p", "empty-state", "No webhook deliveries recorded.")]));
  deliveryStatus.textContent = `Showing ${deliveries.length} recent delivery record${deliveries.length === 1 ? "" : "s"}.`;
}

async function loadDiscordDiagnostics() {
  if (!deliveryList || !diagnosticsList) return;
  deliveryStatus.textContent = "Loading Discord delivery history…";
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
    renderDiagnostics(diagnostics);
    renderDeliveries(deliveries);
  } catch (error) {
    deliveryStatus.textContent = error.message;
  }
}

export function initializeSettings() {
  document.addEventListener("baseline-admin-view-changed", event => {
    if (event.detail?.viewName === "settings") loadSettings();
    if (event.detail?.viewName === "status") loadDiscordDiagnostics();
  });
  discordSettingsForm?.elements.namedItem("discordEnabled").addEventListener("change", event => {
    document.querySelector("#discord-optional-settings").hidden = event.currentTarget.value !== "true";
  });
  discordSettingsForm?.elements.namedItem("discordToken").addEventListener("input", event => {
    if (event.currentTarget.value !== discordTokenMask) event.currentTarget.type = "password";
  });
  document.querySelector("#clear-discord-token")?.addEventListener("click", () => {
    const tokenInput = discordSettingsForm.elements.namedItem("discordToken");
    tokenInput.value = "";
    tokenInput.type = "password";
    tokenInput.focus();
  });
  document.querySelector("#refresh-discord-deliveries")?.addEventListener("click", loadDiscordDiagnostics);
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
    const status = action === "central.settings.save" ? centralSettingsStatus : discordSettingsStatus;
    status.textContent = "Settings saved. Central Server is restarting to apply changes.";
    status.hidden = false;
    if (action === "discord.settings.save") {
      const tokenInput = discordSettingsForm.elements.namedItem("discordToken");
      if (tokenInput.value.trim()) {
        tokenInput.value = discordTokenMask;
        tokenInput.type = "text";
      }
    }
  });
}