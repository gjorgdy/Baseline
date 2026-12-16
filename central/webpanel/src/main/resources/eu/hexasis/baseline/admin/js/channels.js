import { state } from "./state.js";
import { draftCancelButton, node, recordActionButton, resourceEditForm, resourceEditInput } from "./dom.js";

const channelsElement = document.querySelector("#channels");

export function renderChannels(channels, servers) {
  const rows = channels.map(channel => {
    const row = node("tr");
    const server = servers.find(item => item.id === channel.serverId);
    row.append(node("td", "account-id", channel.serverId === null
      ? "Global" : `${server?.name || channel.serverId} (${channel.serverId})`));
    row.append(node("td", "account-id", channel.channelId));
    const displayNameCell = node("td");
    const editForm = resourceEditForm("channel.update", {
      serverId: channel.serverId ?? "*", channelId: channel.channelId
    });
    displayNameCell.append(resourceEditInput(editForm.id, "displayName", channel.displayName,
      "Channel display name", { maxLength: 257, required: true }));
    const actionCell = node("td");
    const actions = node("div", "resource-actions");
    actions.append(editForm, recordActionButton("Delete", "channel.delete", {
      serverId: channel.serverId ?? "*", channelId: channel.channelId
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
  if (state.resourceDrafts.has("channel")) rows.push(createChannelDraftRow(servers));
  channelsElement.replaceChildren(...rows);
}

function createChannelDraftRow(servers) {
  const row = node("tr", "draft-row");
  const serverCell = node("td");
  const channelIdCell = node("td");
  const displayNameCell = node("td");
  const actionCell = node("td");
  const form = resourceEditForm("channel.create", {});
  form.dataset.draftKind = "channel";
  form.querySelector("button[type=submit]").textContent = "Create";
  serverCell.append(serverScopeSelect(form.id, servers));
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

function serverScopeSelect(formId, servers) {
  const select = document.createElement("select");
  select.name = "serverId";
  select.setAttribute("form", formId);
  select.setAttribute("aria-label", "Channel server scope");
  select.className = "resource-edit-input";
  const globalOption = document.createElement("option");
  globalOption.value = "*";
  globalOption.textContent = "Global";
  select.append(globalOption);
  select.dataset.initialValue = "*";
  servers.forEach(server => {
    const option = document.createElement("option");
    option.value = server.id;
    option.textContent = `${server.name} (${server.id})`;
    select.append(option);
  });
  select.dataset.initialValue = select.value;
  return select;
}