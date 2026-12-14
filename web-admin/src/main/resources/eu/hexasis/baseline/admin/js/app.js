import { state } from "./state.js";
import { renderAccounts, updateMinecraftLinkRequirements } from "./accounts.js";
import { openAssociationDialog, openMergeDialog, performAction } from "./actions.js";
import "./audit.js";
import { showToast } from "./dom.js";
import { connectOverviewEvents } from "./overview.js";
import "./statistics.js";
import { cancelResourceDraft, addResourceDraft } from "./resource-drafts.js";
import { renderServers } from "./servers.js";
import { initializeTableSearch } from "./table-search.js";
import { initializeTheme } from "./theme.js";
import { initializeSettings } from "./settings.js";
import { initializeWorldMap } from "./world-map.js";

const accountsElement = document.querySelector("#accounts");
const serversElement = document.querySelector("#servers");

function setView(viewName) {
  document.querySelectorAll(".view").forEach(view => {
    const active = view.id === `view-${viewName}`;
    view.hidden = !active;
    view.classList.toggle("active", active);
  });
  document.querySelectorAll(".nav-button").forEach(button => {
    button.classList.toggle("active", button.dataset.viewTarget === viewName);
  });
}

initializeTheme();
initializeSettings();
initializeTableSearch();
connectOverviewEvents();
document.querySelectorAll("[data-view-target]").forEach(button => button.addEventListener("click", () => setView(button.dataset.viewTarget)));
document.querySelectorAll("[data-open-view]").forEach(button => button.addEventListener("click", () => setView(button.dataset.openView)));
initializeWorldMap();
accountsElement.addEventListener("click", event => {
  const addButton = event.target.closest("[data-add-association]");
  if (addButton) {
    openAssociationDialog(addButton.dataset.addAssociation, addButton.dataset.accountId);
  }
});
serversElement.addEventListener("click", event => {
  const button = event.target.closest("[data-server-id]");
  if (!button) return;
  state.selectedServerId = button.dataset.serverId;
  renderServers(state.overviewData.servers);
});
document.addEventListener("click", event => {
  const createButton = event.target.closest("[data-create-resource]");
  if (createButton) {
    addResourceDraft(createButton.dataset.createResource);
    return;
  }
  const cancelDraft = event.target.closest("[data-cancel-draft]");
  if (cancelDraft) {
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
    openMergeDialog(mergeButton.dataset.mergeAccountId);
    return;
  }
  const button = event.target.closest(".record-action");
  if (!button) return;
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
  const submitButton = form.querySelector("button[type=submit]");
  const fields = Object.fromEntries(new FormData(form).entries());
  let action = form.dataset.emptyAction && !fields.nickname.trim() ? form.dataset.emptyAction : form.dataset.action;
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
  const confirmation = action === "account.merge" ? "Merge the selected users? The oldest account will be retained. This cannot be undone." : null;
  submitButton.disabled = true;
  try {
    const completed = await performAction(action, fields, confirmation, form.dataset.draftKind);
    if (completed && form.classList.contains("action-form") && action !== "central.settings.save") form.reset();
    if (completed && form.closest("dialog")) form.closest("dialog").close();
  } finally {
    submitButton.disabled = false;
  }
});