import { state } from "./state.js";
import { updateMinecraftLinkRequirements } from "./links.js";
import { renderAccounts } from "./users.js";
import { isSettingsAction, openAssociationDialog, openMergeDialog, performAction } from "./actions.js";
import "./audit_log.js";
import { showToast } from "./dom.js";
import { connectOverviewEvents } from "./overview.js";
import { openPlayerStatistics } from "./player_stats.js";
import { cancelResourceDraft, addResourceDraft } from "./resource-drafts.js";
import { renderServers } from "./servers.js";
import { initializeTableSearch } from "./table-search.js";
import { initializeFilterClearButtons } from "./filter-clear.js";
import { initializeTheme } from "./theme.js";
import { initializeSettings } from "./settings.js";
import { initializeScrollFade } from "./scroll-fade.js";
import { initializeWorldMap } from "./world_map.js";
import { initializeViewerMode, isViewerMode } from "./viewer-mode.js";

const accountsElement = document.querySelector("#accounts");
const serversElement = document.querySelector("#servers");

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
initializeTableSearch();
initializeFilterClearButtons();
initializeScrollFade();
connectOverviewEvents();
document.addEventListener("baseline-admin-route-changed", event => {
  const { viewName, accountId = "", accountSearch = "" } = event.detail;
  if (viewName === "links") {
    state.selectedLinkUserId = accountId;
    const linkUserFilter = document.querySelector("#link-user-filter");
    linkUserFilter.value = accountId;
    if (!accountId || Array.from(linkUserFilter.options, option => option.value).includes(accountId)) {
      linkUserFilter.dispatchEvent(new Event("change", { bubbles: true }));
    }
  } else {
    state.selectedLinkUserId = "";
  }
  if (viewName === "accounts" && accountId) accountsElement.dataset.accountFilterId = accountId;
  else delete accountsElement.dataset.accountFilterId;
  if (viewName === "accounts") {
    const accountSearchInput = document.querySelector("#account-filter");
    accountSearchInput.value = accountSearch;
    accountSearchInput.dispatchEvent(new Event("input", { bubbles: true }));
  }
});
document.addEventListener("baseline-admin-open-view", event => {
  const { viewName, serverId = "", playerUserId = "" } = event.detail;
  if (viewName === "servers" && serverId && state.overviewData) {
    state.selectedServerId = serverId;
    renderServers(state.overviewData.servers);
  }
  if (viewName === "statistics") openPlayerStatistics(playerUserId);
});
initializeWorldMap();
accountsElement.addEventListener("click", event => {
  const addButton = event.target.closest("[data-add-association]");
  if (addButton && !isViewerMode()) {
    openAssociationDialog(addButton.dataset.addAssociation, addButton.dataset.accountId);
  }
});
serversElement.addEventListener("click", event => {
  const button = event.target.closest("[data-server-id]");
  if (!button) return;
  state.selectedServerId = state.selectedServerId === button.dataset.serverId ? null : button.dataset.serverId;
  renderServers(state.overviewData.servers);
});
document.addEventListener("filter-clear", event => {
  if (event.target.id === "account-filter") delete accountsElement.dataset.accountFilterId;
});
document.addEventListener("click", event => {
  const closeServerDetails = event.target.closest("[data-close-server-details]");
  if (closeServerDetails) {
    state.selectedServerId = null;
    renderServers(state.overviewData.servers);
    return;
  }
  const createButton = event.target.closest("[data-create-resource]");
  if (createButton) {
    if (isViewerMode()) return;
    addResourceDraft(createButton.dataset.createResource);
    return;
  }
  const cancelDraft = event.target.closest("[data-cancel-draft]");
  if (cancelDraft) {
    if (isViewerMode()) return;
    cancelResourceDraft(cancelDraft.dataset.cancelDraft);
    return;
  }
  const closeDialog = event.target.closest("[data-close-dialog]");
  if (closeDialog) {
    closeDialog.closest("dialog").close();
    return;
  }
  const mergeButton = event.target.closest("[data-merge-account-id]");
  if (mergeButton) {
    if (isViewerMode()) return;
    openMergeDialog(mergeButton.dataset.mergeAccountId);
    return;
  }
  const button = event.target.closest(".record-action");
  if (!button || isViewerMode()) return;
  performAction(button.dataset.action, JSON.parse(button.dataset.fields), button.dataset.confirm);
});
document.querySelector("#copy-server-token").addEventListener("click", async () => {
  const tokenInput = document.querySelector("#server-token-value");
  tokenInput.select();
  try {
    await navigator.clipboard.writeText(tokenInput.value);
    showToast("Token copied");
  } catch {
    showToast("Select and copy the token manually");
  }
});
document.querySelector("#logout-button")?.addEventListener("click", async () => {
  try {
    const response = await fetch("/auth/logout", {
      method: "POST",
      headers: { "X-CSRF-Token": document.querySelector('meta[name="csrf-token"]').content }
    });
    if (!response.ok) throw new Error("Sign out failed");
    window.location.assign("/auth/login");
  } catch (error) {
    showToast(error.message);
  }
});
document.querySelector("#server-token-dialog").addEventListener("close", () => {
  document.querySelector("#server-token-value").value = "";
});
document.addEventListener("submit", async event => {
  const form = event.target.closest(".action-form, .resource-edit-form");
  if (!form) return;
  event.preventDefault();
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
    const completed = await performAction(action, fields, confirmation, form.dataset.draftKind);
    if (completed && form.classList.contains("action-form") && !isSettingsAction(action)) {
      const channelSelect = ["chat.say", "event.broadcast"].includes(action)
        ? form.elements.namedItem("channel") : null;
      const selectedChannel = channelSelect?.value;
      form.reset();
      if (channelSelect) channelSelect.value = selectedChannel;
    }
    if (completed && form.closest("dialog")) form.closest("dialog").close();
  } finally {
    submitButton.disabled = false;
  }
});