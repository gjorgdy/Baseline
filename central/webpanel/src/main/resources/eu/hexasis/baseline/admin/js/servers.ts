import { state } from "./state.js";
import { draftCancelButton, node, recordActionButton, resourceEditForm, resourceEditInput } from "./dom.js";

const serversElement = document.querySelector("#servers");

export function renderServers(servers) {
  if (!servers.some(server => server.id === state.selectedServerId)) state.selectedServerId = null;
  renderServerDetails(servers.find(server => server.id === state.selectedServerId));
  const rows = servers.map(server => {
    const row = node("tr");
    const nameCell = node("td");
    const editForm = resourceEditForm("server.update", { serverId: server.id });
    nameCell.append(resourceEditInput(editForm.id, "displayName", server.name, "Server display name", {
      maxLength: 128, required: true
    }));
    const platformCell = node("td", server.platform ? "" : "muted", formatPlatformName(server.platform));
    const profilePictureCell = node("td");
    profilePictureCell.append(resourceEditInput(editForm.id, "profilePictureUrl", server.profilePictureUrl,
      "Profile picture URL", { type: "url", maxLength: 2048 }));
    const serverIdCell = node("td", "account-id");
    const selectButton = node("button", "record-select", server.id);
    selectButton.type = "button";
    selectButton.dataset.serverId = server.id;
    selectButton.setAttribute("aria-pressed", String(server.id === state.selectedServerId));
    serverIdCell.append(selectButton);
    const status = node("span", server.online ? "status online" : "status offline", server.online ? "Online" : "Offline");
    const statusCell = node("td");
    statusCell.append(status);
    const actionCell = node("td");
    const actionGroup = node("div", "server-actions");
    actionGroup.append(editForm);
    actionGroup.append(recordActionButton("Reset token", "server.token", { serverId: server.id },
      `Reset the connection token for ${server.name}?`, "quiet-button small-button"));
    const deleteButton = recordActionButton("Delete", "server.delete", { serverId: server.id },
      `Permanently delete server ${server.name}? Its server-scoped roles and assignments will also be removed.`,
      "quiet-button small-button destructive-button");
    deleteButton.disabled = server.online;
    if (server.online) {
      deleteButton.title = "Disconnect this server before deleting it";
      deleteButton.setAttribute("aria-label", `Delete ${server.name} after disconnecting it`);
    }
    actionGroup.append(deleteButton);
    actionCell.append(actionGroup);
    row.append(serverIdCell, nameCell, platformCell, profilePictureCell, statusCell, actionCell);
    if (server.id === state.selectedServerId) row.classList.add("selected-row");
    return row;
  });
  if (!servers.length && !state.resourceDrafts.has("server")) {
    const row = node("tr");
    const cell = node("td", "muted", "No servers have been registered.");
    cell.colSpan = 6;
    row.append(cell);
    rows.push(row);
  }
  if (state.resourceDrafts.has("server")) rows.push(createServerDraftRow());
  serversElement.replaceChildren(...rows);
}

function renderServerDetails(server) {
  const detailsPanel = document.querySelector(".server-details-panel");
  const title = document.querySelector("#server-details-title");
  const subtitle = document.querySelector("#server-details-subtitle");
  const emptyState = document.querySelector("#server-details-empty");
  const content = document.querySelector("#server-details-content");
  const closeButton = document.querySelector("[data-close-server-details]");
  detailsPanel.hidden = !server;
  if (!server) {
    title.textContent = "Selected server";
    subtitle.textContent = "Select a server to view its live details.";
    emptyState.hidden = false;
    content.hidden = true;
    closeButton.hidden = true;
    return;
  }

  title.textContent = server.name;
  subtitle.textContent = server.id;
  emptyState.hidden = true;
  content.hidden = false;
  closeButton.hidden = false;

  const liveStatus = server.liveStatus;
  const onlineUsers = liveStatus?.online_users || [];
  const onlineUserDetails = liveStatus?.online_user_details || onlineUsers.map(userId => ({ nickname: userId }));
  document.querySelector("#server-online-count").textContent = liveStatus
    ? String(onlineUsers.length)
    : server.online ? "—" : "0";
  document.querySelector("#server-uptime").textContent = liveStatus
    ? formatUptime(liveStatus.uptimeSeconds)
    : server.online ? "Waiting for telemetry" : "Offline";
  const onlinePlayerList = document.querySelector("#server-online-players");
  if (liveStatus) {
    onlinePlayerList.replaceChildren(...(onlineUserDetails.length
      ? onlineUserDetails.map(user => node("div", "server-player-row", user.nickname || "Unknown user"))
      : [node("p", "muted", "No linked users are online.")]));
  } else {
    onlinePlayerList.replaceChildren(node("p", "muted", server.online
      ? "Waiting for live user data…" : "Server is offline."));
  }

  const whitelistedPlayers = server.whitelistedPlayers || [];
  document.querySelector("#server-whitelist-count").textContent = `(${whitelistedPlayers.length})`;
  const whitelistList = document.querySelector("#server-whitelisted-players");
  if (!whitelistedPlayers.length) {
    whitelistList.replaceChildren(node("p", "muted", "No whitelisted players."));
    return;
  }
  whitelistList.replaceChildren(...whitelistedPlayers.map(player => {
    const row = node("div", "server-player-row server-whitelist-row");
    row.append(node("span", "", player.username));
    const removeButton = recordActionButton("Remove", "server.whitelist.remove", {
      serverId: server.id,
      playerUuid: player.id
    }, `Remove ${player.username} from ${server.name}'s whitelist? This also revokes roles granting that access, which may remove other permissions.`,
    "quiet-button small-button destructive-button");
    removeButton.setAttribute("aria-label", `Remove ${player.username} from the ${server.name} whitelist`);
    row.append(removeButton);
    return row;
  }));
}

function formatUptime(uptimeSeconds) {
  const totalSeconds = Math.max(0, Math.floor(uptimeSeconds));
  const days = Math.floor(totalSeconds / 86400);
  const hours = Math.floor((totalSeconds % 86400) / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const parts = [];
  if (days) parts.push(`${days}d`);
  if (hours || days) parts.push(`${hours}h`);
  parts.push(`${minutes}m`);
  return parts.join(" ");
}

function formatPlatformName(platform) {
  if (!platform) return "Unknown";
  return platform.charAt(0).toUpperCase() + platform.slice(1);
}

function createServerDraftRow() {
  const row = node("tr", "draft-row");
  const nameCell = node("td");
  const serverIdCell = node("td");
  const platformCell = node("td", "muted", "Assigned on connection");
  const statusCell = node("td", "muted", "Not connected");
  const actionCell = node("td");
  const actionGroup = node("div", "server-actions");
  const form = resourceEditForm("server.register", {});
  form.dataset.draftKind = "server";
  form.querySelector("button[type=submit]").textContent = "Create";
  serverIdCell.append(resourceEditInput(form.id, "serverId", "", "Server ID", { required: true }));
  nameCell.append(resourceEditInput(form.id, "displayName", "", "Server display name", {
    maxLength: 128, required: true
  }));
  actionGroup.append(form, draftCancelButton("server"));
  actionCell.append(actionGroup);
  const profilePictureCell = node("td");
  profilePictureCell.append(resourceEditInput(form.id, "profilePictureUrl", "", "Profile picture URL", {
    type: "url", maxLength: 2048
  }));
  row.append(serverIdCell, nameCell, platformCell, profilePictureCell, statusCell, actionCell);
  return row;
}