import { state } from "./state.js";
import { draftCancelButton, node, recordActionButton, resourceEditForm, resourceEditInput } from "./dom.js";

export function renderDiscordMappings(data) {
  renderMappingRows(document.querySelector("#channel-mappings"), data.discordChannels,
    "baselineChannel", "discordChannelId", "discord.channel.link", "discord.channel.unlink",
    "No channel mappings configured.");
  renderMappingRows(document.querySelector("#discord-role-mappings"), data.discordRoles,
    "baselineRole", "discordRoleId", "discord.role.link", "discord.role.unlink", "No role mappings configured.");
}

function renderMappingRows(container, mappings, sourceKey, destinationKey, editAction, unlinkAction, emptyMessage) {
  const draftKind = sourceKey === "baselineChannel" ? "channel-mapping" : "role-mapping";
  const rows = mappings.map(mapping => {
    const row = node("tr");
    row.append(node("td", "account-id", mapping[sourceKey]));
    const editForm = resourceEditForm(editAction, { [sourceKey]: mapping[sourceKey] });
    const destinationCell = node("td");
    destinationCell.append(resourceEditInput(editForm.id, destinationKey, mapping[destinationKey],
      destinationKey === "discordChannelId" ? "Discord channel ID" : "Discord role ID", { required: true }));
    const actionCell = node("td");
    const actionGroup = node("div", "resource-actions");
    const unlink = recordActionButton("Unlink", unlinkAction, { [sourceKey]: mapping[sourceKey] },
      `Remove the mapping for ${mapping[sourceKey]}?`, "quiet-button small-button");
    actionGroup.append(editForm, unlink);
    actionCell.append(actionGroup);
    row.append(destinationCell, actionCell);
    return row;
  });
  if (!mappings.length && !state.resourceDrafts.has(draftKind)) {
    const row = node("tr");
    const cell = node("td", "muted", emptyMessage);
    cell.colSpan = 3;
    row.append(cell);
    rows.push(row);
  }
  if (state.resourceDrafts.has(draftKind)) {
    const row = node("tr", "draft-row");
    const sourceCell = node("td");
    const destinationCell = node("td");
    const actionCell = node("td");
    const actionGroup = node("div", "resource-actions");
    const form = resourceEditForm(editAction, {});
    form.dataset.draftKind = draftKind;
    form.querySelector("button[type=submit]").textContent = "Create";
    sourceCell.append(resourceEditInput(form.id, sourceKey, "", sourceKey === "baselineChannel"
      ? "Baseline channel" : "Baseline role", {
      required: true, list: sourceKey === "baselineChannel" ? "channel-options" : "role-options"
    }));
    destinationCell.append(resourceEditInput(form.id, destinationKey, "",
      destinationKey === "discordChannelId" ? "Discord channel ID" : "Discord role ID", { required: true }));
    actionGroup.append(form, draftCancelButton(draftKind));
    actionCell.append(actionGroup);
    row.append(sourceCell, destinationCell, actionCell);
    rows.push(row);
  }
  container.replaceChildren(...rows);
}