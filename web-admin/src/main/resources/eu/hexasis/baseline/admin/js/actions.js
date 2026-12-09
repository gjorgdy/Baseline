import { state } from "./state.js";
import { createActionForm, node, showToast } from "./dom.js";
import { addActionLogEntry, updateActionLogEntry } from "./notifications.js";
import { refreshOverview } from "./overview.js";

export async function performAction(action, fields, confirmation, draftKind = null) {
  if (confirmation && !window.confirm(confirmation)) return false;
  const logEntry = addActionLogEntry(action, "Applying changes…", "pending");
  try {
    const response = await fetch("/api/action", {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "application/json" },
      body: JSON.stringify({ action, fields })
    });
    const result = await response.json();
    if (!response.ok) throw new Error(result.error || "Operation failed");
    const actionMessage = action === "server.token"
      ? "Token reset. Save the new credential from the dialog."
      : result.message || "Changes saved.";
    updateActionLogEntry(logEntry, actionMessage, "success");
    if (action === "server.register") state.selectedServerId = fields.serverId;
    if (draftKind) state.resourceDrafts.delete(draftKind);
    const successMessage = action === "chat.say" ? "Message sent"
      : action === "event.broadcast" ? "Event sent" : "Changes saved";
    showToast(successMessage);
    await refreshOverview();
    if (action === "server.token") showServerToken(result.message || "");
    return true;
  } catch (error) {
    updateActionLogEntry(logEntry, error.message, "error");
    showToast(error.message);
    return false;
  }
}

export function openMergeDialog(accountId) {
  const account = state.accountRows.find(candidate => candidate.id === accountId);
  if (!account) return;
  const options = state.accountRows
    .filter(candidate => candidate.id !== accountId)
    .map(candidate => ({
      value: candidate.id,
      label: candidate.nickname ? `${candidate.nickname} (${candidate.id})` : candidate.id
    }));
  const dialog = document.querySelector("#account-merge-dialog");
  const form = createActionForm("account.merge", "Merge user", [
    { name: "otherAccountId", label: "Merge with", type: "select", options, placeholder: "Select a user", required: true }
  ], "Merge users", { accountId });
  form.querySelector("h3").id = "account-merge-title";
  const cancel = node("button", "quiet-button", "Cancel");
  cancel.type = "button";
  cancel.dataset.closeDialog = "true";
  form.append(cancel);
  dialog.replaceChildren(form);
  dialog.showModal();
  form.querySelector("select")?.focus();
}

export function openAssociationDialog(kind, accountId) {
  const dialog = document.querySelector("#association-dialog");
  const form = kind === "identity"
    ? createActionForm("account.link", "Add identity mapping", [
      { name: "platform", label: "Platform", type: "select", options: ["minecraft", "discord"] },
      { name: "externalId", label: "External ID", required: true }
    ], "Add mapping", { accountId })
    : createActionForm("role.grant", "Add role", [
      { name: "roleReference", label: "Role", type: "select", options: state.overviewData.roles || [],
        placeholder: "Select a role", required: true }
    ], "Add role", { accountId });
  if (kind === "role") form.dataset.roleSelection = "true";
  const cancel = node("button", "quiet-button", "Cancel");
  cancel.type = "button";
  cancel.dataset.closeDialog = "true";
  form.append(cancel);
  dialog.replaceChildren(form);
  dialog.showModal();
  form.querySelector("input:not([type=hidden]), select")?.focus();
}

function showServerToken(message) {
  const token = message.match(/:\s*([A-Za-z0-9_-]+)\s*$/)?.[1];
  if (!token) return;
  document.querySelector("#server-token-value").value = token;
  document.querySelector("#server-token-dialog").showModal();
}