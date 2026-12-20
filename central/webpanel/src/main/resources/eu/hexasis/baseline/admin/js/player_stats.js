import { node } from "./dom.js";
import { initializeDateRangeFilter } from "./date-range-filter.js";

const statisticsView = document.querySelector("#view-statistics");
const statisticsForm = document.querySelector("#statistics-filter");
const statisticsRange = document.querySelector("#statistics-range");
const statisticsStartDate = document.querySelector("#statistics-start-date");
const statisticsEndDate = document.querySelector("#statistics-end-date");
const statisticsServer = document.querySelector("#statistics-server");
const statisticsUser = document.querySelector("#statistics-user");
const statisticsStatus = document.querySelector("#statistics-status");
const statisticsSummary = document.querySelector("#statistics-summary");
const activityList = document.querySelector("#statistics-activity");
const dateRangeFilter = initializeDateRangeFilter({
  range: statisticsRange,
  startDate: statisticsStartDate,
  endDate: statisticsEndDate,
  startDateField: document.querySelector("#statistics-start-date-field"),
  endDateField: document.querySelector("#statistics-end-date-field")
});
let latestRequest = 0;
let requestedPlayerId = "";

function formatNumber(value) {
  return new Intl.NumberFormat().format(value || 0);
}

function formatDuration(milliseconds) {
  const totalMinutes = Math.floor((milliseconds || 0) / 60_000);
  const days = Math.floor(totalMinutes / 1_440);
  const hours = Math.floor((totalMinutes % 1_440) / 60);
  const minutes = totalMinutes % 60;
  if (days) return `${days}d ${hours}h`;
  if (hours) return `${hours}h ${minutes}m`;
  return `${minutes}m`;
}

function summaryCard(label, value, hidden = false) {
  const card = node("div", "stat");
  card.hidden = hidden;
  card.append(node("span", "stat-label", label), node("strong", "stat-value", value));
  return card;
}

function updateServerOptions(options) {
  const selectedServer = statisticsServer.value;
  const serverOptions = [node("option", "", "All servers")];
  serverOptions[0].value = "";
  for (const server of options) {
    const option = node("option", "", server.name);
    option.value = server.serverId;
    serverOptions.push(option);
  }
  statisticsServer.replaceChildren(...serverOptions);
  if ([...statisticsServer.options].some(option => option.value === selectedServer)) {
    statisticsServer.value = selectedServer;
  }
}

function updateUserOptions(options) {
  const selectedUser = statisticsUser.value;
  const userOptions = [node("option", "", "All players")];
  userOptions[0].value = "";
  for (const user of options) {
    const option = node("option", "", user.label);
    option.value = user.userId;
    userOptions.push(option);
  }
  statisticsUser.replaceChildren(...userOptions);
  if ([...statisticsUser.options].some(option => option.value === selectedUser)) {
    statisticsUser.value = selectedUser;
  }
}

function renderSummary(statistics, hasUserFilter) {
  const live = statistics.live;
  statisticsSummary.replaceChildren(
    summaryCard("Players online", formatNumber(live.playersNow)),
    summaryCard("Connected game servers", formatNumber(live.connectedGameServers), hasUserFilter),
    summaryCard("Peak · 24 hours", formatNumber(statistics.dailyPeak)),
    summaryCard("Peak · 7 days", formatNumber(statistics.weeklyPeak)),
    summaryCard("Unique players", formatNumber(statistics.uniquePlayers), hasUserFilter),
    summaryCard("First recorded", formatNumber(statistics.firstTimePlayers)),
    summaryCard("Returning", formatNumber(statistics.returningPlayers)),
    summaryCard("Play time", formatDuration(statistics.totalPlaytimeMillis)),
    summaryCard("Average session", formatDuration(statistics.averageSessionMillis)),
    summaryCard("Median session", formatDuration(statistics.medianSessionMillis))
  );
}

function renderActivity(points) {
  if (!points.length) {
    activityList.replaceChildren(emptyRow("No activity recorded for this period."));
    return;
  }
  const width = 960;
  const height = 340;
  const plotLeft = 52;
  const plotRight = width - 52;
  const plotTop = 34;
  const plotBottom = height - 46;
  const maxPlayers = Math.max(1, ...points.map(point => point.activePlayers));
  const maxJoins = Math.max(1, ...points.map(point => point.joins));
  const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
  svg.setAttribute("viewBox", `0 0 ${width} ${height}`);
  svg.setAttribute("class", "activity-chart-svg");
  svg.setAttribute("role", "img");
  svg.setAttribute("aria-labelledby", "statistics-activity-svg-title statistics-activity-svg-description");
  svg.append(
    svgElement("title", { id: "statistics-activity-svg-title" }, "Joins and active players"),
    svgElement("desc", { id: "statistics-activity-svg-description" },
      points.map(point => `${point.label}: ${point.activePlayers} active players, ${point.joins} joins`).join("; "))
  );

  for (let tick = 0; tick <= 4; tick++) {
    const ratio = tick / 4;
    const y = plotBottom - ratio * (plotBottom - plotTop);
    svg.append(
      svgElement("line", { x1: plotLeft, x2: plotRight, y1: y, y2: y, class: "activity-gridline" }),
      svgElement("text", { x: plotLeft - 8, y: y + 4, class: "activity-axis-label", "text-anchor": "end" },
        formatNumber(Math.round(maxPlayers * ratio))),
      svgElement("text", { x: plotRight + 8, y: y + 4, class: "activity-axis-label" },
        formatNumber(Math.round(maxJoins * ratio)))
    );
  }

  const xForIndex = index => points.length === 1
    ? (plotLeft + plotRight) / 2
    : plotLeft + (index / (points.length - 1)) * (plotRight - plotLeft);
  const activeCoordinates = points.map((point, index) =>
    `${xForIndex(index)},${plotBottom - (point.activePlayers / maxPlayers) * (plotBottom - plotTop)}`).join(" ");
  const joinCoordinates = points.map((point, index) =>
    `${xForIndex(index)},${plotBottom - (point.joins / maxJoins) * (plotBottom - plotTop)}`).join(" ");
  svg.append(
    svgElement("polyline", { points: activeCoordinates, class: "activity-line activity-line-players" }),
    svgElement("polyline", { points: joinCoordinates, class: "activity-line activity-line-joins" })
  );

  if (points.length === 1) {
    const point = points[0];
    svg.append(
      svgElement("circle", {
        cx: xForIndex(0),
        cy: plotBottom - (point.activePlayers / maxPlayers) * (plotBottom - plotTop),
        r: 4,
        class: "activity-point-marker activity-line-players"
      }),
      svgElement("circle", {
        cx: xForIndex(0),
        cy: plotBottom - (point.joins / maxJoins) * (plotBottom - plotTop),
        r: 4,
        class: "activity-point-marker activity-line-joins"
      })
    );
  }

  const labelIndexes = [...new Set([0, Math.floor((points.length - 1) / 2), points.length - 1])];
  for (const index of labelIndexes) {
    svg.append(svgElement("text", {
      x: xForIndex(index),
      y: height - 15,
      class: "activity-axis-label",
      "text-anchor": index === 0 ? "start" : index === points.length - 1 ? "end" : "middle"
    }, points[index].label));
  }
  const legend = node("div", "activity-chart-legend");
  legend.append(
    node("span", "activity-legend activity-legend-players", "Active players · left axis"),
    node("span", "activity-legend activity-legend-joins", "Joins · right axis")
  );
  activityList.replaceChildren(svg, legend);
}

function svgElement(tagName, attributes, text = null) {
  const element = document.createElementNS("http://www.w3.org/2000/svg", tagName);
  for (const [name, value] of Object.entries(attributes)) element.setAttribute(name, value);
  if (text !== null) element.textContent = text;
  return element;
}

function renderServerEngagement(servers, hasUserFilter) {
  document.querySelector("[data-general-statistics]").hidden = hasUserFilter;
  const rows = servers.map(server => {
    const row = node("tr");
    row.append(node("td", "", server.name));
    if (!hasUserFilter) row.append(node("td", "", formatNumber(server.uniquePlayers)));
    row.append(node("td", "", formatNumber(server.sessions)), node("td", "", formatDuration(server.playtimeMillis)));
    return row;
  });
  document.querySelector("#statistics-server-engagement").replaceChildren(
    ...(rows.length ? rows : [emptyRow("No sessions in this period.", hasUserFilter ? 3 : 4)])
  );
}

function renderLiveServers(live, hasUserFilter) {
  document.querySelector("#statistics-live-card").hidden = hasUserFilter;
  const rows = live.byServer.map(server => {
    const row = node("tr");
    row.append(
      node("td", "", server.name),
      node("td", "", formatNumber(server.playersNow)),
      node("td", "", server.connected ? "Connected" : "Offline")
    );
    return row;
  });
  document.querySelector("#statistics-live-servers").replaceChildren(
    ...(rows.length ? rows : [emptyRow("No configured servers.", 3)])
  );
}

function renderActivePlayerState(state, hasUserFilter) {
  const card = document.querySelector("#statistics-active-player-card");
  const description = document.querySelector("#statistics-active-player-state");
  card.hidden = !hasUserFilter;
  if (!hasUserFilter) return;
  if (!state?.active) {
    description.textContent = "This player does not have an active server session.";
    return;
  }
  const startedAt = new Date(state.startedAt);
  description.replaceChildren(
    node("strong", "", `Active on ${state.serverName}`),
    document.createTextNode(` for ${formatDuration(state.durationMillis)} · started `),
    Object.assign(node("time"), { dateTime: startedAt.toISOString(), textContent: startedAt.toLocaleString(undefined, { timeZone: "UTC" }) + " UTC" })
  );
}

function renderChatVolume(entries, hasUserFilter) {
  const card = document.querySelector("#statistics-chat-volume-card");
  card.hidden = hasUserFilter;
  if (hasUserFilter) return;
  const rows = entries.map(entry => {
    const row = node("tr");
    row.append(
      node("td", "", entry.serverId),
      node("td", "", entry.platform),
      node("td", "", formatNumber(entry.messages)),
      node("td", "", formatNumber(entry.fanoutFailures))
    );
    return row;
  });
  document.querySelector("#statistics-chat-volume").replaceChildren(
    ...(rows.length ? rows : [emptyRow("No chat or relay volume recorded.", 4)])
  );
}

function emptyRow(message, columns = 1) {
  if (columns > 1) {
    const row = node("tr");
    const cell = node("td", "muted", message);
    cell.colSpan = columns;
    row.append(cell);
    return row;
  }
  return node("p", "empty-state", message);
}

async function refreshStatistics() {
  if (!statisticsView || !statisticsStatus) return;
  const requestId = ++latestRequest;
  statisticsStatus.textContent = "Loading player statistics…";
  const query = new URLSearchParams({ range: statisticsRange.value });
  const dateRangeError = dateRangeFilter.appendTo(query);
  if (dateRangeError) {
    statisticsStatus.textContent = dateRangeError;
    return;
  }
  if (statisticsServer.value) query.set("serverId", statisticsServer.value);
  if (statisticsUser.value) query.set("userId", statisticsUser.value);
  try {
    const response = await fetch(`/api/statistics?${query}`, { headers: { Accept: "application/json" } });
    if (!response.ok) throw new Error("Player statistics could not be loaded");
    const statistics = await response.json();
    if (requestId !== latestRequest) return;
    const hasUserFilter = Boolean(statisticsUser.value);
    updateServerOptions(statistics.serverOptions);
    updateUserOptions(statistics.userOptions);
    if (requestedPlayerId) {
      const selectedPlayer = [...statisticsUser.options]
        .find(option => option.value === requestedPlayerId);
      const playerId = requestedPlayerId;
      requestedPlayerId = "";
      if (selectedPlayer) {
        statisticsUser.value = playerId;
        refreshStatistics();
        return;
      }
    }
    renderSummary(statistics, hasUserFilter);
    renderActivity(statistics.activity);
    renderServerEngagement(statistics.serverEngagement, hasUserFilter);
    renderLiveServers(statistics.live, hasUserFilter);
    renderActivePlayerState(statistics.activePlayerState, hasUserFilter);
    renderChatVolume(statistics.chatRelayVolume, hasUserFilter);
    const period = dateRangeFilter.periodLabel();
    statisticsStatus.textContent = hasUserFilter
      ? `Showing ${period} for the selected player; general player counts and aggregate chat/relay volume are hidden.`
      : `Showing ${period} of aggregate activity; times are UTC.`;
  } catch (error) {
    if (requestId !== latestRequest) return;
    statisticsStatus.textContent = error.message;
  }
}

export function openPlayerStatistics(playerId = "") {
  requestedPlayerId = playerId;
  if (playerId) {
    const playerOption = [...statisticsUser.options].find(option => option.value === playerId);
    if (playerOption) {
      requestedPlayerId = "";
      statisticsUser.value = playerId;
    } else {
      statisticsUser.value = "";
    }
  } else {
    statisticsUser.value = "";
  }
  refreshStatistics();
}

statisticsForm?.addEventListener("submit", event => {
  event.preventDefault();
  refreshStatistics();
});
statisticsRange?.addEventListener("change", refreshStatistics);
statisticsServer?.addEventListener("change", refreshStatistics);
statisticsUser?.addEventListener("change", refreshStatistics);
statisticsStartDate?.addEventListener("change", () => {
  if (statisticsRange.value === "custom") refreshStatistics();
});
statisticsEndDate?.addEventListener("change", () => {
  if (statisticsRange.value === "custom") refreshStatistics();
});
statisticsForm?.querySelector("[data-clear-filters]")?.addEventListener("click", () => {
  dateRangeFilter.reset();
  statisticsServer.value = "";
  statisticsUser.value = "";
  refreshStatistics();
});
document.querySelector("#refresh-statistics")?.addEventListener("click", refreshStatistics);
document.querySelector('[data-view-target="statistics"]')?.addEventListener("click", refreshStatistics);
document.addEventListener("baseline-admin-action-completed", () => {
  if (statisticsView && !statisticsView.hidden) refreshStatistics();
});