import { state } from "./state.js";
import { updateMinecraftLinkRequirements } from "./links.js";
import { isSettingsAction, openAssociationDialog, openMergeDialog, performAction } from "./actions.js";
import "./audit_log.js";
import { connectOverviewEvents } from "./overview.js";
import { openPlayerStatistics } from "./player_stats.js";
import { initializeTheme } from "./theme.js";
import { initializeSettings } from "./settings.js";
import { initializeScrollFade } from "./scroll-fade.js";
import { initializeWorldMap } from "./world_map.js";
import { initializeViewerMode, isViewerMode } from "./viewer-mode.js";


function linkReplacementConfirmation(action, fields) {
  if (!["account.link", "account.linkUsername"].includes(action)) return null;
  const platform = action === "account.linkUsername" ? "minecraft" : fields.platform;
  const account = state.accountRows.find(candidate => candidate.id === fields.accountId);
  const existingLink = account?.links.find(link => link.platform === platform);
  if (!existingLink) return null;
  if (action === "account.link" && existingLink.externalId.toLowerCase() === fields.externalId.toLowerCase()) return null;
  fields.confirmReplacement = true;
  const platformName = `${platform[0].toUpperCase()}${platform.slice(1)}`;
  return `Replace the existing ${platformName} identity ${existingLink.externalId} on account ${account.id}?`;
}

initializeViewerMode();
initializeTheme();
initializeSettings();
initializeScrollFade();
connectOverviewEvents();
document.addEventListener("baseline-admin-open-view", event => {
  const { viewName, playerUserId = "" } = event.detail;
  if (viewName === "statistics") openPlayerStatistics(playerUserId);
});
initializeWorldMap();
document.addEventListener("baseline-admin-record-action", event => {
  if (!isViewerMode()) performAction(event.detail.action, event.detail.fields, event.detail.confirmation);
});
document.addEventListener("baseline-admin-merge-account", event => {
  if (!isViewerMode()) openMergeDialog(event.detail.accountId);
});
document.addEventListener("baseline-admin-add-association", event => {
  if (!isViewerMode()) openAssociationDialog(event.detail.association, event.detail.accountId);
});
async function submitAction(form) {
  if (isViewerMode()) return;
  const submitButton = form.querySelector("button[type=submit]");
  const fields = Object.fromEntries(new FormData(form).entries());
  let action = form.dataset.emptyAction && !fields.nickname.trim() ? form.dataset.emptyAction : form.dataset.action;
  if (form.dataset.unofficialPlatformLinkDraft) {
    fields.accountId = fields.accountId.trim();
    fields.platform = fields.platform.trim();
    fields.externalId = fields.externalId.trim();
    form.elements.namedItem("platform").value = fields.platform;
    form.elements.namedItem("externalId").value = fields.externalId;
    if (!form.reportValidity()) return;
  }
  if (form.dataset.minecraftLinkDraft) {
    const usernameInput = form.elements.namedItem("minecraftUsername");
    const uuidInput = form.elements.namedItem("externalId");
    fields.accountId = fields.accountId.trim();
    fields.minecraftUsername = fields.minecraftUsername.trim();
    fields.externalId = fields.externalId.trim();
    usernameInput.value = fields.minecraftUsername;
    uuidInput.value = fields.externalId;
    updateMinecraftLinkRequirements(usernameInput, uuidInput);
    if (!form.reportValidity()) return;
    if (fields.minecraftUsername) {
      action = "account.linkUsername";
      delete fields.externalId;
      delete fields.platform;
    } else {
      delete fields.minecraftUsername;
    }
  }
  if (action === "account.link") {
    fields.accountId = fields.accountId.trim();
    fields.externalId = fields.externalId.trim();
  }
  if (form.dataset.roleSelection) {
    const separator = fields.roleReference.lastIndexOf("/");
    fields.scope = fields.roleReference.slice(0, separator);
    fields.roleId = fields.roleReference.slice(separator + 1);
    delete fields.roleReference;
  }
  const confirmation = linkReplacementConfirmation(action, fields)
    || (action === "account.merge" ? "Merge the selected users? The oldest account will be retained. This cannot be undone." : null);
  submitButton.disabled = true;
  try {
    const operationForm = form.classList.contains("action-form") && !isSettingsAction(action);
    const channelSelect = operationForm && ["chat.say", "event.broadcast"].includes(action)
      ? form.elements.namedItem("channel") : null;
    const selectedChannel = fields.channel || channelSelect?.value;
    const completed = await performAction(action, fields, confirmation, form.dataset.draftKind);
    if (completed && operationForm) {
      form.reset();
      if (channelSelect) {
        channelSelect.value = selectedChannel;
        document.dispatchEvent(new CustomEvent("baseline-admin-operation-channel-restored", {
          detail: { action, channel: selectedChannel }
        }));
      }
    }
    if (completed && form.closest("dialog")) form.closest("dialog").close();
  } finally {
    submitButton.disabled = false;
  }
}

document.addEventListener("baseline-admin-submit-action", event => submitAction(event.detail.form));