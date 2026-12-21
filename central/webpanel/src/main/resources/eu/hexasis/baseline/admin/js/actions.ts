import { state } from "./state.js";
import { createActionForm, node, showToast } from "./dom.js";
import { refreshOverview } from "./overview.js";
import { isViewerMode } from "./viewer-mode.js";

const settingsActions = new Set(["central.settings.save", "discord.settings.save"]);

export function isSettingsAction(action) {
  return settingsActions.has(action);
}

export async function performAction(action, fields, confirmation, draftKind = null) {
  if (isViewerMode()) {
    showToast("Viewer access is read-only");
    return false;
  }
  if (confirmation && !window.confirm(confirmation)) return false;
  let succeeded = false;
  try {
    const response = await fetch("/api/action", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Accept: "application/json",
        "X-CSRF-Token": document.querySelector('meta[name="csrf-token"]').content
      },
      body: JSON.stringify({ action, fields })
    });
    const result = await response.json();
    if (!response.ok) throw new Error(result.error || "Operation failed");
    if (action === "server.register") state.selectedServerId = fields.serverId;
    if (draftKind) state.resourceDrafts.delete(draftKind);
    const successMessage = isSettingsAction(action) ? result.message
      : action === "chat.say" ? "Message sent"
      : action === "event.broadcast" ? "Event sent" : "Changes saved";
    showToast(successMessage);
    succeeded = true;
    if (isSettingsAction(action)) return true;
    await refreshOverview();
    if (action === "server.token") showServerToken(result.message || "");
    return true;
  } catch (error) {
    showToast(error.message);
    return false;
  } finally {
    document.dispatchEvent(new CustomEvent("baseline-admin-action-completed", {
      detail: { action, succeeded, draftKind }
    }));
  }
}

export function openMergeDialog(accountId) {
  if (isViewerMode()) return;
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
  if (isViewerMode()) return;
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