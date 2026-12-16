import { state } from "./state.js";
import { renderAccountLinks, renderAccounts } from "./accounts.js";
import { renderChannels } from "./channels.js";
import { renderDiscordMappings } from "./discord-mappings.js";
import { node, showToast } from "./dom.js";
import { renderRoles } from "./roles.js";
import { renderServers } from "./servers.js";
import { appendRelayTraffic, clearRelayTraffic } from "./relay-traffic.js";
import { updateWorldMapServerOptions } from "./world-map.js";
import { isViewerMode } from "./viewer-mode.js";

const statsElement = document.querySelector("#stats");
let eventStream;

function renderStats(stats, counts) {
  const values = [
    ["Accounts", counts.accounts],
    ["Online players", stats.onlinePlayers ?? 0],
    ["Connected game servers", stats.connectedServers ?? 0],
    ["Registered game servers", stats.registeredServers ?? 0],
    ["Linked accounts", stats.linkedAccounts ?? 0],
    ["Linked channels", stats.linkedChannels ?? 0],
    ["Mapped Discord roles", stats.linkedRoles ?? 0],
    ["Role inheritance", stats.parentRoles ?? 0]
  ];
  statsElement.replaceChildren(...values.map(([label, value]) => {
    const card = node("div", "stat");
    card.append(node("span", "stat-label", label), node("strong", "stat-value", String(value)));
    return card;
  }));
}

function editableFieldKey(input) {
  const form = input.form;
  if (!form) return null;
  const identity = [...form.querySelectorAll('input[type="hidden"]')]
    .map(field => [field.name, field.value])
    .sort(([leftName, leftValue], [rightName, rightValue]) =>
      leftName.localeCompare(rightName) || leftValue.localeCompare(rightValue));
  return JSON.stringify([form.dataset.action, identity, input.name]);
}

function captureEditableValues() {
  const focusedInput = document.activeElement;
  const values = new Map();
  document.querySelectorAll(".resource-edit-input").forEach(input => {
    const key = editableFieldKey(input);
    if (!key || (input !== focusedInput && input.value === input.dataset.initialValue)) return;
    const supportsTextSelection = ["text", "search", "url", "tel", "password"].includes(input.type);
    values.set(key, {
      value: input.value,
      focused: input === focusedInput,
      selectionStart: supportsTextSelection ? input.selectionStart : null,
      selectionEnd: supportsTextSelection ? input.selectionEnd : null
    });
  });
  return values;
}

function restoreEditableValues(values) {
  document.querySelectorAll(".resource-edit-input").forEach(input => {
    const value = values.get(editableFieldKey(input));
    if (!value) return;
    input.value = value.value;
    if (!value.focused) return;
    input.focus({ preventScroll: true });
    if (typeof value.selectionStart === "number" && typeof input.setSelectionRange === "function") {
      input.setSelectionRange(value.selectionStart, value.selectionEnd);
    }
  });
}

function renderList(container, rows, emptyMessage) {
  if (!rows.length) {
    container.replaceChildren(node("p", "muted", emptyMessage));
    return;
  }
  container.replaceChildren(...rows.map(([name, value]) => {
    const row = node("div", "list-row");
    row.append(node("strong", "", name), node("span", "", value));
    return row;
  }));
}

function populateDatalist(id, values) {
  const datalist = document.querySelector(`#${id}`);
  datalist.replaceChildren(...[...new Set(values)].map(value => {
    const option = document.createElement("option");
    option.value = value;
    return option;
  }));
}

function populateSelectOptions(selector, values, defaultValue, placeholder = null) {
  const options = [...new Set(values)];
  document.querySelectorAll(selector).forEach(select => {
    const selectedValue = options.includes(select.value) ? select.value : defaultValue;
    const optionElements = options.map(value => {
      const option = document.createElement("option");
      option.value = value;
      option.textContent = value;
      return option;
    });
    if (placeholder !== null) {
      const placeholderOption = document.createElement("option");
      placeholderOption.value = "";
      placeholderOption.textContent = placeholder;
      optionElements.unshift(placeholderOption);
    }
    select.replaceChildren(...optionElements);
    select.value = selectedValue;
  });
}

function renderActionChoices(data) {
  const serverIds = data.servers.map(server => server.id);
  const connectedServers = data.servers.filter(server => server.online);
  const connectedServerIds = connectedServers.map(server => server.id);
  const connectedServerNames = connectedServers.map(server => server.name);
  const globalChannel = data.globalChannel || "baseline/general";
  const generalName = globalChannel.substring(globalChannel.indexOf("/") + 1);
  populateDatalist("server-options", serverIds);
  populateDatalist("scope-options", ["*", ...serverIds]);
  populateSelectOptions("#view-operations select[name=channel]", ["global", globalChannel,
    ...connectedServerIds.flatMap(serverId => [serverId, `${serverId}/${generalName}`]), ...connectedServerNames], "global");
  populateDatalist("channel-options", (data.channels || []).map(channel => channel.reference));
  populateDatalist("role-options", data.roles || []);
}

export function renderOverview(data) {
  const editableValues = captureEditableValues();
  state.overviewData = data;
  state.accountRows = data.accounts;
  document.querySelector("#account-count").textContent = String(data.accounts.length);
  document.querySelector("#account-link-count").textContent = String(data.accounts.reduce(
    (total, account) => total + account.links.length, 0));
  document.querySelector("#server-count").textContent = String(data.servers.length);
  document.querySelector("#channel-count").textContent = String((data.channels || []).length);
  document.querySelector("#role-count").textContent = String((data.roles || []).length);
  document.querySelector("#discord-mapping-count").textContent = String(data.discordChannels.length + data.discordRoles.length);
  renderStats(data.statistics, { accounts: state.accountRows.length });
  renderAccounts();
  renderAccountLinks(data);
  renderActionChoices(data);
  renderServers(data.servers);
  renderChannels(data.channels || [], data.servers);
  renderRoles(data);
  updateWorldMapServerOptions(data.servers);
  renderList(document.querySelector("#overview-servers"), data.servers.map(server => [server.name, server.online ? "Online" : "Offline"]), "No servers registered.");
  const mappings = [
    ...data.discordChannels.map(mapping => [mapping.baselineChannel, `#${mapping.discordChannelId}`]),
    ...data.discordRoles.map(mapping => [mapping.baselineRole, mapping.discordRoleId])
  ];
  renderList(document.querySelector("#overview-mappings"), mappings, "No Discord mappings configured.");
  renderDiscordMappings(data);
  restoreEditableValues(editableValues);
}

export async function refreshOverview() {
  try {
    const response = await fetch("/api/overview", { headers: { Accept: "application/json" } });
    const data = await response.json();
    if (!response.ok) throw new Error(data.error || "Could not load overview");
    renderOverview(data);
  } catch (error) {
    showToast(error.message);
  }
}

export function connectOverviewEvents() {
  const connectionStatus = document.querySelector("#connection-status");
  const connect = () => {
    const url = isViewerMode() ? "/api/events?viewer=true" : "/api/events";
    eventStream = new EventSource(url);
    eventStream.addEventListener("open", () => {
      connectionStatus.textContent = "Live updates connected";
      connectionStatus.dataset.state = "connected";
    });
    eventStream.addEventListener("overview", event => {
      try {
        renderOverview(JSON.parse(event.data));
        connectionStatus.textContent = "Live updates connected";
        connectionStatus.dataset.state = "connected";
      } catch {
        connectionStatus.textContent = "Update data unavailable";
        connectionStatus.dataset.state = "error";
      }
    });
    eventStream.addEventListener("relay-traffic", event => {
      if (isViewerMode()) return;
      try {
        appendRelayTraffic(JSON.parse(event.data));
      } catch {
        // Ignore malformed live traffic events without interrupting overview updates.
      }
    });
    eventStream.addEventListener("admin-error", () => {
      connectionStatus.textContent = "Update temporarily unavailable";
      connectionStatus.dataset.state = "error";
    });
    eventStream.addEventListener("error", () => {
      connectionStatus.textContent = "Reconnecting to live updates";
      connectionStatus.dataset.state = "reconnecting";
    });
  };
  connect();
  window.addEventListener("viewer-mode-changed", event => {
    if (event.detail.enabled) clearRelayTraffic();
    eventStream.close();
    connect();
  });
}