import { state } from "./state.js";
import { notifyRequestFailure, showToast } from "./dom.js";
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
    if (action === "server.token") document.dispatchEvent(new CustomEvent("baseline-admin-server-token", {
      detail: { message: result.message || "" }
    }));
    return true;
  } catch (error) {
    notifyRequestFailure(error, "The action could not be completed. Try again.");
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
  document.dispatchEvent(new CustomEvent("baseline-admin-open-merge-dialog", {
    detail: { accountId, options }
  }));
}

export function openAssociationDialog(kind, accountId) {
  if (isViewerMode()) return;
  document.dispatchEvent(new CustomEvent("baseline-admin-open-association-dialog", {
    detail: { kind, accountId, roles: state.overviewData?.roles || [] }
  }));
}
