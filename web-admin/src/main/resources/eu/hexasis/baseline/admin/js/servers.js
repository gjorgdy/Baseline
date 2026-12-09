import { state } from "./state.js";
import { draftCancelButton, node, recordActionButton, resourceEditForm, resourceEditInput } from "./dom.js";

const serversElement = document.querySelector("#servers");

export function renderServers(servers) {
  if (!servers.some(server => server.id === state.selectedServerId)) state.selectedServerId = servers[0]?.id || null;
  const rows = servers.map(server => {
    const row = node("tr");
    const nameCell = node("td");
    const editForm = resourceEditForm("server.update", { serverId: server.id });
    nameCell.append(resourceEditInput(editForm.id, "displayName", server.name, "Server display name", {
      maxLength: 128, required: true
    }));
    const profilePictureCell = node("td");
    profilePictureCell.append(resourceEditInput(editForm.id, "profilePictureUrl", server.profilePictureUrl,
      "Profile picture URL", { type: "url", maxLength: 2048 }));
    const identifierCell = node("td", "account-id");
    const selectButton = node("button", "record-select", server.id);
    selectButton.type = "button";
    selectButton.dataset.serverId = server.id;
    selectButton.setAttribute("aria-pressed", String(server.id === state.selectedServerId));
    identifierCell.append(selectButton);
    row.append(nameCell, profilePictureCell, identifierCell);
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
    row.append(statusCell, actionCell);
    if (server.id === state.selectedServerId) row.classList.add("selected-row");
    return row;
  });
  if (!servers.length && !state.resourceDrafts.has("server")) {
    const row = node("tr");
    const cell = node("td", "muted", "No servers have been registered.");
    cell.colSpan = 5;
    row.append(cell);
    rows.push(row);
  }
  if (state.resourceDrafts.has("server")) rows.push(createServerDraftRow());
  serversElement.replaceChildren(...rows);
}

function createServerDraftRow() {
  const row = node("tr", "draft-row");
  const nameCell = node("td");
  const identifierCell = node("td");
  const statusCell = node("td", "muted", "Not connected");
  const actionCell = node("td");
  const actionGroup = node("div", "server-actions");
  const form = resourceEditForm("server.register", {});
  form.dataset.draftKind = "server";
  form.querySelector("button[type=submit]").textContent = "Create";
  identifierCell.append(resourceEditInput(form.id, "serverId", "", "Server ID", { required: true }));
  nameCell.append(resourceEditInput(form.id, "displayName", "", "Server display name", {
    maxLength: 128, required: true
  }));
  actionGroup.append(form, draftCancelButton("server"));
  actionCell.append(actionGroup);
  const profilePictureCell = node("td");
  profilePictureCell.append(resourceEditInput(form.id, "profilePictureUrl", "", "Profile picture URL", {
    type: "url", maxLength: 2048
  }));
  row.append(nameCell, profilePictureCell, identifierCell, statusCell, actionCell);
  return row;
}