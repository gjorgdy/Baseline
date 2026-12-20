import { state } from "./state.js";
import { draftCancelButton, node, recordActionButton, resourceEditForm, resourceEditInput } from "./dom.js";
import { formatServerScope } from "./server-scopes.js";

const channelsElement = document.querySelector("#channels");

export function renderChannels(channels, servers, centralServerId = "central", centralServerName = "Central") {
  const rows = channels.map(channel => {
    const row = node("tr");
    const scope = channel.serverId === null || channel.serverId === centralServerId
      ? centralServerId : channel.serverId;
    row.append(node("td", "account-id", formatServerScope(scope, servers, centralServerName, centralServerId)));
    row.append(node("td", "account-id", channel.channelId));
    const displayNameCell = node("td");
    const editForm = resourceEditForm("channel.update", {
      serverId: scope, channelId: channel.channelId
    });
    displayNameCell.append(resourceEditInput(editForm.id, "displayName", channel.displayName,
      "Channel display name", { maxLength: 257, required: true }));
    const actionCell = node("td");
    const actions = node("div", "resource-actions");
    actions.append(editForm, recordActionButton("Delete", "channel.delete", {
      serverId: scope, channelId: channel.channelId
    }, `Delete channel ${channel.reference}?`, "quiet-button small-button destructive-button"));
    actionCell.append(actions);
    row.append(displayNameCell, actionCell);
    return row;
  });
  if (!channels.length && !state.resourceDrafts.has("channel")) {
    const row = node("tr");
    const emptyCell = node("td", "muted", "No channels have been registered.");
    emptyCell.colSpan = 4;
    row.append(emptyCell);
    rows.push(row);
  }
  if (state.resourceDrafts.has("channel")) {
    rows.push(createChannelDraftRow(servers, centralServerId, centralServerName));
  }
  channelsElement.replaceChildren(...rows);
}

function createChannelDraftRow(servers, centralServerId, centralServerName) {
  const row = node("tr", "draft-row");
  const serverCell = node("td");
  const channelIdCell = node("td");
  const displayNameCell = node("td");
  const actionCell = node("td");
  const form = resourceEditForm("channel.create", {});
  form.dataset.draftKind = "channel";
  form.querySelector("button[type=submit]").textContent = "Create";
  serverCell.append(serverScopeSelect(form.id, servers, centralServerId, centralServerName));
  channelIdCell.append(resourceEditInput(form.id, "channelId", "", "Channel ID", {
    required: true, pattern: "[a-z0-9]+([a-z0-9_-]*[a-z0-9]+)?", maxLength: 128
  }));
  displayNameCell.append(resourceEditInput(form.id, "displayName", "", "Channel display name", {
    maxLength: 257
  }));
  const actions = node("div", "resource-actions");
  actions.append(form, draftCancelButton("channel"));
  actionCell.append(actions);
  row.append(serverCell, channelIdCell, displayNameCell, actionCell);
  return row;
}

function serverScopeSelect(formId, servers, centralServerId, centralServerName) {
  const select = document.createElement("select");
  select.name = "serverId";
  select.setAttribute("form", formId);
  select.setAttribute("aria-label", "Channel server scope");
  select.className = "resource-edit-input";
  const globalOption = document.createElement("option");
  globalOption.value = centralServerId;
  globalOption.textContent = formatServerScope(centralServerId, servers, centralServerName, centralServerId);
  select.append(globalOption);
  select.dataset.initialValue = centralServerId;
  servers.forEach(server => {
    const option = document.createElement("option");
    option.value = server.id;
    option.textContent = formatServerScope(server.id, servers, centralServerName, centralServerId);
    select.append(option);
  });
  select.dataset.initialValue = select.value;
  return select;
}