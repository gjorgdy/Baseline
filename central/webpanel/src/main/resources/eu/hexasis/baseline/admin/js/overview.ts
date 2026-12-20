import { state } from "./state.js";
import { renderAccountLinks } from "./links.js";
import { renderAccounts } from "./users.js";
import { renderChannels } from "./channels.js";
import { renderDiscordMappings } from "./mappings.js";
import { node, showToast } from "./dom.js";
import { renderRoles } from "./roles.js";
import { renderServers } from "./servers.js";
import { appendRelayTraffic, clearRelayTraffic } from "./relay_traffic.js";
import { reloadForNewServerStartup } from "./server-startup.js";
import { updateWorldMapServerOptions } from "./world_map.js";
import { isViewerMode } from "./viewer-mode.js";
import { formatServerScope } from "./server-scopes.js";

const statsElement = document.querySelector("#stats");
let eventStream;
let heartbeatRefreshInterval;

function renderStats(stats) {
  const values = [
    ["Online Players", stats.onlinePlayers ?? 0],
    ...(stats.onlineDiscordUsers === undefined ? [] : [["Online Discord Users", stats.onlineDiscordUsers]]),
    ["Messages (last hour)", stats.messagesLastHour ?? 0],
    ["Messages (last day)", stats.messagesLastDay ?? 0],
    ["Packets (last hour)", stats.packetsLastHour ?? 0],
    ["Packets (last day)", stats.packetsLastDay ?? 0]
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
    const nameElement = name instanceof Node ? name : node("strong", "", name);
    const valueElement = value instanceof Node ? value : node("span", "", value);
    row.append(nameElement, valueElement);
    return row;
  }));
}

function createOverviewGotoButton(viewName, label, dataName, dataValue) {
  const button = node("button", "overview-goto-button");
  button.type = "button";
  button.dataset.openView = viewName;
  if (dataValue) button.dataset[dataName] = dataValue;
  button.setAttribute("aria-label", label);
  button.title = label;
  const icon = document.createElementNS("http://www.w3.org/2000/svg", "svg");
  icon.setAttribute("viewBox", "0 0 24 24");
  icon.setAttribute("width", "16");
  icon.setAttribute("height", "16");
  icon.setAttribute("aria-hidden", "true");
  const path = document.createElementNS("http://www.w3.org/2000/svg", "path");
  path.setAttribute("d", "M14 4h6v6M20 4 11 13M18 13v6a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h6");
  path.setAttribute("fill", "none");
  path.setAttribute("stroke", "currentColor");
  path.setAttribute("stroke-width", "2.25");
  path.setAttribute("stroke-linecap", "round");
  path.setAttribute("stroke-linejoin", "round");
  icon.append(path);
  button.append(icon);
  return button;
}

function renderServerCapacity(servers) {
  const container = document.querySelector("#overview-servers");
  if (!servers.length) {
    container.replaceChildren(node("p", "muted", "No servers registered."));
    return;
  }
  const sortedServers = [...servers].sort((left, right) =>
    Number(right.online === true) - Number(left.online === true));
  container.replaceChildren(...sortedServers.map(server => {
    const row = node("div", "overview-server-row");
    const heading = node("div", "overview-server-heading");
    const status = server.health === "healthy" || (server.health == null && server.online)
      ? ["online", "Healthy"] : server.health === "waiting"
        ? ["", "Awaiting status"] : ["offline", "Offline"];
    const name = node("div", "overview-server-name");
    name.append(node("strong", "", server.name),
      createOverviewGotoButton("servers", `Go to Servers page for ${server.name}`, "serverId", server.id));
    heading.append(name, node("span", `status ${status[0]}`.trim(), status[1]));
    row.append(heading);

    const capacity = node("div", "overview-server-capacity");
    const hasCapacity = Number.isFinite(server.playerCount) && Number.isFinite(server.maxPlayers)
      && server.maxPlayers > 0;
    const values = node("span", "muted");
    if (hasCapacity) {
      const playerCount = Math.max(0, server.playerCount);
      const maxPlayers = Math.max(1, server.maxPlayers);
      values.append(`${playerCount} / ${maxPlayers} players · ${formatUptime(server.uptimeSeconds)} · Heartbeat: `);
    } else {
      values.append("Capacity unavailable · Heartbeat: ");
    }
    values.append(formatHeartbeatTime(server.lastHeartbeatAtMillis, true));
    capacity.append(values);
    row.append(capacity);
    return row;
  }));
}

function formatUptime(uptimeSeconds) {
  if (!Number.isFinite(uptimeSeconds) || uptimeSeconds < 0) return "uptime unavailable";
  const minutes = Math.floor(uptimeSeconds / 60);
  const days = Math.floor(minutes / 1440);
  const hours = Math.floor(minutes % 1440 / 60);
  const remainingMinutes = minutes % 60;
  if (days) return `${days}d ${hours}h uptime`;
  if (hours) return `${hours}h ${remainingMinutes}m uptime`;
  return `${remainingMinutes}m uptime`;
}

function formatHeartbeatTime(heartbeatAtMillis, relativeToNow = false) {
  if (!Number.isFinite(heartbeatAtMillis)) return node("span", "", "Unavailable");
  const heartbeatAt = new Date(heartbeatAtMillis);
  if (Number.isNaN(heartbeatAt.getTime())) return node("span", "", "Unavailable");
  const displayTime = relativeToNow ? formatTimeAgo(heartbeatAt.getTime())
    : heartbeatAt.toLocaleString(undefined, { dateStyle: "medium", timeStyle: "medium" });
  const time = node("time", "muted", displayTime);
  time.dateTime = heartbeatAt.toISOString();
  if (relativeToNow) time.dataset.relativeTime = String(heartbeatAt.getTime());
  return time;
}

function formatTimeAgo(timestamp) {
  const elapsedSeconds = Math.max(0, Math.floor((Date.now() - timestamp) / 1000));
  if (elapsedSeconds < 60) return `${elapsedSeconds}s ago`;
  const elapsedMinutes = Math.floor(elapsedSeconds / 60);
  if (elapsedMinutes < 60) return `${elapsedMinutes}m ago`;
  const elapsedHours = Math.floor(elapsedMinutes / 60);
  if (elapsedHours < 24) return `${elapsedHours}h ago`;
  return `${Math.floor(elapsedHours / 24)}d ago`;
}

function updateRelativeHeartbeatTimes() {
  document.querySelectorAll("time[data-relative-time]").forEach(time => {
    const timestamp = Number(time.dataset.relativeTime);
    if (Number.isFinite(timestamp)) time.textContent = formatTimeAgo(timestamp);
  });
}

function renderRecentPlayerActivity(events) {
  const container = document.querySelector("#overview-player-activity");
  if (!events.length) {
    container.replaceChildren(node("p", "muted", "No recent player joins or leaves."));
    return;
  }
  container.replaceChildren(...events.slice(0, 20).map(event => {
    const joined = event.type === "join";
    const row = node("div", "overview-player-activity-entry");
    const details = node("div", "overview-player-activity-details");
    details.append(node("strong", "", event.playerName || "Unknown player"),
      node("span", "", `${joined ? "joined" : "left"} · ${formatPlatformName(event.platform)} · ${event.serverName || "Unknown server"}`));
    const occurredAt = new Date(event.occurredAtMillis);
    row.append(details, node("time", joined ? "status online" : "status offline",
      Number.isNaN(occurredAt.getTime()) ? "—" : occurredAt.toLocaleTimeString()));
    if (!Number.isNaN(occurredAt.getTime())) row.lastElementChild.dateTime = occurredAt.toISOString();
    return row;
  }));
}

function renderActivityTrend(samples) {
  const container = document.querySelector("#overview-activity-trend");
  if (!samples.length) {
    container.replaceChildren(node("p", "muted", "Collecting online-player samples."));
    return;
  }
  const svgNamespace = "http://www.w3.org/2000/svg";
  const svg = document.createElementNS(svgNamespace, "svg");
  svg.classList.add("overview-trend-chart");
  svg.setAttribute("viewBox", "0 0 640 180");
  svg.setAttribute("role", "img");
  svg.setAttribute("aria-label", "Online player count over the last hour");
  const points = samples.slice(-61);
  const maximum = Math.max(1, ...points.map(point => point.onlinePlayers));
  const chartPoints = points.map((point, index) => {
    const x = points.length === 1 ? 320 : 26 + index / (points.length - 1) * 588;
    const y = 145 - point.onlinePlayers / maximum * 112;
    return { x, y };
  });
  [33, 89, 145].forEach(y => {
    const line = document.createElementNS(svgNamespace, "line");
    line.setAttribute("x1", "26");
    line.setAttribute("x2", "614");
    line.setAttribute("y1", String(y));
    line.setAttribute("y2", String(y));
    line.classList.add("overview-trend-gridline");
    svg.append(line);
  });
  const polyline = document.createElementNS(svgNamespace, "polyline");
  polyline.setAttribute("points", chartPoints.map(point => `${point.x},${point.y}`).join(" "));
  polyline.classList.add("overview-trend-line");
  svg.append(polyline);
  chartPoints.forEach(point => {
    const circle = document.createElementNS(svgNamespace, "circle");
    circle.setAttribute("cx", String(point.x));
    circle.setAttribute("cy", String(point.y));
    circle.setAttribute("r", points.length === 1 ? "4" : "2.5");
    circle.classList.add("overview-trend-point");
    svg.append(circle);
  });
  const range = node("div", "overview-trend-range");
  range.append(node("span", "", "60 minutes ago"), node("span", "", "Now"));
  container.replaceChildren(svg, range);
}

function populateDatalist(id, values) {
  const datalist = document.querySelector(`#${id}`);
  datalist.replaceChildren(...[...new Set(values)].map(value => {
    const option = document.createElement("option");
    option.value = typeof value === "string" ? value : value.value;
    if (typeof value !== "string") option.label = value.label;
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
  const centralServerName = data.centralServerName || "Central";
  const centralServerId = data.centralServerId || "central";
  const serverIds = data.servers.map(server => server.id);
  const globalChannel = data.globalChannel || `${centralServerId}/general`;
  populateDatalist("server-options", serverIds);
  populateDatalist("scope-options", [
    { value: centralServerId, label: formatServerScope(centralServerId, data.servers,
      centralServerName, centralServerId) },
    ...data.servers.map(server => ({
      value: server.id,
      label: formatServerScope(server.id, data.servers, centralServerName, centralServerId)
    }))
  ]);
  populateSelectOptions("#view-operations select[name=channel]", [globalChannel,
    ...(data.channels || []).map(channel => channel.reference)], globalChannel);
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
  renderStats(data.statistics);
  renderAccounts();
  renderAccountLinks(data);
  renderActionChoices(data);
  renderServers(data.servers);
  renderChannels(data.channels || [], data.servers, data.centralServerId || "central",
    data.centralServerName || "Central");
  renderRoles(data);
  updateWorldMapServerOptions(data.servers);
  renderServerCapacity(data.servers);
  renderList(document.querySelector("#overview-players"), (data.onlinePlayers || []).map(player => {
    const name = node("span", "overview-player-name");
    name.append(node("strong", "", player.name),
      createOverviewGotoButton("statistics", `Go to Player Stats page for ${player.name}`,
        "playerUserId", player.userId));
    return [name, `${formatPlatformName(player.platform)} · ${player.serverName}`];
  }), "No players are online.");
  renderRecentPlayerActivity(data.recentPlayerActivity || []);
  renderActivityTrend(data.activityTrend || []);
  renderDiscordStatus(data.discordStatus);
  renderDiscordMappings(data);
  restoreEditableValues(editableValues);
}

function renderDiscordStatus(discordStatus) {
  const panel = document.querySelector("#overview-discord-panel");
  panel.hidden = !discordStatus;
  if (!discordStatus) return;
  const connected = discordStatus.connected === true;
  const onlineUsers = discordStatus.onlineUsers ?? 0;
  const rows = [
    ["Bot connection", node("span", connected ? "status online" : "status offline",
      connected ? "Connected" : "Disconnected")],
    [discordStatus.guildName || "Configured guild", onlineUsers === 1 ? "1 online user" : `${onlineUsers} online users`],
    ["Last heartbeat", formatHeartbeatTime(discordStatus.lastHeartbeatAtMillis, true)]
  ];
  renderList(document.querySelector("#overview-discord-status"), rows, "Discord status unavailable.");
}

function formatPlatformName(platform) {
  if (!platform) return "Unknown platform";
  return platform.charAt(0).toUpperCase() + platform.slice(1);
}

function renderOverviewAudit(entries) {
  const auditList = document.querySelector("#overview-audit");
  if (!auditList || isViewerMode()) return;
  if (!Array.isArray(entries) || !entries.length) {
    auditList.replaceChildren(node("p", "muted", "No administrative actions recorded."));
    return;
  }
  auditList.replaceChildren(...entries.slice(0, 20).map(entry => {
    const row = node("div", "overview-audit-entry");
    const details = node("div", "overview-audit-details");
    details.append(node("strong", "", entry.action || "Unknown action"),
      node("span", "", formatAuditTarget(entry.target)));
    const meta = node("div", "overview-audit-meta");
    const occurredAt = new Date(entry.occurredAt);
    const time = node("time", "", Number.isNaN(occurredAt.getTime()) ? entry.occurredAt || "—"
      : occurredAt.toLocaleString());
    if (!Number.isNaN(occurredAt.getTime())) time.dateTime = occurredAt.toISOString();
    meta.append(time, node("span", entry.outcome === "success" ? "status online" : "status offline",
      entry.outcome === "success" ? "Succeeded" : "Failed"));
    row.append(details, meta);
    return row;
  }));
}

function formatAuditTarget(target) {
  if (!target) return "No target details";
  try {
    const values = JSON.parse(target);
    return Object.entries(values).map(([name, value]) => `${name}: ${value}`).join(", ") || "No target details";
  } catch {
    return target;
  }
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
  if (heartbeatRefreshInterval === undefined) {
    heartbeatRefreshInterval = window.setInterval(updateRelativeHeartbeatTimes, 1000);
  }
  const connectionStatus = document.querySelector("#connection-status");
  const connect = () => {
    const url = isViewerMode() ? "/api/events?viewer=true" : "/api/events";
    eventStream = new EventSource(url);
    eventStream.addEventListener("open", () => {
      connectionStatus.textContent = "Live updates connected";
      connectionStatus.dataset.state = "connected";
    });
    eventStream.addEventListener("server-started", event => {
      reloadForNewServerStartup(event.data);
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
    eventStream.addEventListener("overview-audit", event => {
      if (isViewerMode()) return;
      try {
        renderOverviewAudit(JSON.parse(event.data));
      } catch {
        renderOverviewAudit([]);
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