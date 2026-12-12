import { node } from "./dom.js";

const statisticsView = document.querySelector("#view-statistics");
const statisticsForm = document.querySelector("#statistics-filter");
const statisticsRange = document.querySelector("#statistics-range");
const statisticsServer = document.querySelector("#statistics-server");
const statisticsUser = document.querySelector("#statistics-user");
const statisticsStatus = document.querySelector("#statistics-status");
const statisticsSummary = document.querySelector("#statistics-summary");
const activityList = document.querySelector("#statistics-activity");
let latestRequest = 0;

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

function summaryCard(label, value) {
  const card = node("div", "stat");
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

function renderSummary(statistics) {
  const live = statistics.live;
  statisticsSummary.replaceChildren(
    summaryCard("Players online", formatNumber(live.playersNow)),
    summaryCard("Connected game servers", formatNumber(live.connectedGameServers)),
    summaryCard("Peak · 24 hours", formatNumber(statistics.dailyPeak)),
    summaryCard("Peak · 7 days", formatNumber(statistics.weeklyPeak)),
    summaryCard("Unique players", formatNumber(statistics.uniquePlayers)),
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
  const maxPlayers = Math.max(1, ...points.map(point => point.activePlayers));
  const maxJoins = Math.max(1, ...points.map(point => point.joins));
  const rows = points.map(point => {
    const item = node("li", "activity-point");
    const time = node("time", "activity-time", point.label);
    time.dateTime = new Date(point.bucketStart).toISOString();
    const measures = node("div", "activity-measures");
    measures.append(progressMeasure("Active players", point.activePlayers, maxPlayers));
    measures.append(progressMeasure("Joins", point.joins, maxJoins));
    item.append(time, measures);
    return item;
  });
  activityList.replaceChildren(...rows);
}

function progressMeasure(label, value, maximum) {
  const measure = node("div", "activity-measure");
  measure.append(node("span", "activity-measure-label", `${label}: ${formatNumber(value)}`));
  const progress = node("progress", "activity-progress");
  progress.max = maximum;
  progress.value = value;
  progress.setAttribute("aria-label", label);
  measure.append(progress);
  return measure;
}

function renderServerEngagement(servers) {
  const rows = servers.map(server => {
    const row = node("tr");
    row.append(
      node("td", "", server.name),
      node("td", "", formatNumber(server.uniquePlayers)),
      node("td", "", formatNumber(server.sessions)),
      node("td", "", formatDuration(server.playtimeMillis))
    );
    return row;
  });
  document.querySelector("#statistics-server-engagement").replaceChildren(
    ...(rows.length ? rows : [emptyRow("No sessions in this period.", 4)])
  );
}

function renderLiveServers(live) {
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

function renderChatVolume(entries) {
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
  return node("li", "muted", message);
}

async function refreshStatistics() {
  if (!statisticsView || !statisticsStatus) return;
  const requestId = ++latestRequest;
  statisticsStatus.textContent = "Loading player statistics…";
  const query = new URLSearchParams({ range: statisticsRange.value });
  if (statisticsServer.value) query.set("serverId", statisticsServer.value);
  if (statisticsUser.value) query.set("userId", statisticsUser.value);
  try {
    const response = await fetch(`/api/statistics?${query}`, { headers: { Accept: "application/json" } });
    if (!response.ok) throw new Error("Player statistics could not be loaded");
    const statistics = await response.json();
    if (requestId !== latestRequest) return;
    updateServerOptions(statistics.serverOptions);
    updateUserOptions(statistics.userOptions);
    renderSummary(statistics);
    renderActivity(statistics.activity);
    renderServerEngagement(statistics.serverEngagement);
    renderLiveServers(statistics.live);
    renderChatVolume(statistics.chatRelayVolume);
    statisticsStatus.textContent = `Showing ${statistics.range} of aggregate activity; times are UTC. Chat and relay volume is not filtered by player.`;
  } catch (error) {
    if (requestId !== latestRequest) return;
    statisticsStatus.textContent = error.message;
  }
}

statisticsForm?.addEventListener("submit", event => {
  event.preventDefault();
  refreshStatistics();
});
document.querySelector("#refresh-statistics")?.addEventListener("click", refreshStatistics);
document.querySelector('[data-view-target="statistics"]')?.addEventListener("click", refreshStatistics);
document.addEventListener("baseline-admin-action-completed", () => {
  if (statisticsView && !statisticsView.hidden) refreshStatistics();
});