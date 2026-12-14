import { node } from "./dom.js";

const settingsForm = document.querySelector("#central-settings-form");
const settingsStatus = document.querySelector("#central-settings-status");
const tokenStatus = document.querySelector("#discord-token-status");
const deliveryList = document.querySelector("#discord-deliveries");
const deliveryStatus = document.querySelector("#discord-deliveries-status");
const diagnosticsList = document.querySelector("#discord-diagnostics");

async function loadSettings() {
  if (!settingsForm) return;
  settingsStatus.textContent = "Loading settings…";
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
      ? "A bot token is stored."
      : "No bot token is stored.";
    settingsStatus.textContent = "";
  } catch (error) {
    settingsStatus.textContent = error.message;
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
  document.querySelector('[data-view-target="settings"]')?.addEventListener("click", () => {
    loadSettings();
    loadDiscordDiagnostics();
  });
  document.querySelector("#refresh-discord-deliveries")?.addEventListener("click", loadDiscordDiagnostics);
  document.addEventListener("baseline-admin-action-completed", event => {
    if (event.detail?.action === "central.settings.save") loadSettings();
  });
}