import { state } from "./state.js";
import {
  createActionForm,
  draftCancelButton,
  node,
  recordActionButton,
  resourceEditForm,
  resourceEditInput
} from "./dom.js";

const accountsElement = document.querySelector("#accounts");
const discordAccountLinksElement = document.querySelector("#discord-account-links");
const minecraftAccountLinksElement = document.querySelector("#minecraft-account-links");
const filterElement = document.querySelector("#account-filter");

export function renderAccounts() {
  const query = filterElement.value.trim().toLowerCase();
  const filtered = state.accountRows.filter(account =>
    [account.id, account.nickname ?? "", ...account.links.map(link => `${link.platform} ${link.externalId}`)]
      .join(" ").toLowerCase().includes(query));
  if (!filtered.length) {
    const row = node("tr");
    const cell = node("td", "muted", state.accountRows.length ? "No matching accounts." : "No accounts have been created.");
    cell.colSpan = 4;
    row.append(cell);
    const rows = [row];
    if (state.resourceDrafts.has("account")) rows.push(createAccountDraftRow());
    accountsElement.replaceChildren(...rows);
    document.querySelector("#account-detail").replaceChildren(node("p", "empty-state", "Choose an account from the directory to view its record."));
    return;
  }
  if (!filtered.some(account => account.id === state.selectedAccountId)) {
    state.selectedAccountId = filtered[0].id;
  }
  accountsElement.replaceChildren(...filtered.map(account => {
    const row = node("tr");
    const idCell = node("td");
    const selectButton = node("button", "record-select", account.id);
    selectButton.type = "button";
    selectButton.dataset.accountId = account.id;
    selectButton.setAttribute("aria-pressed", String(account.id === state.selectedAccountId));
    idCell.append(selectButton);
    const nicknameCell = node("td");
    const editForm = resourceEditForm("account.nickname", { accountId: account.id }, "account.clearNickname");
    nicknameCell.append(resourceEditInput(editForm.id, "nickname", account.nickname, "Nickname", { maxLength: 32 }));
    const rolesCell = node("td");
    renderAccountAssociations(rolesCell, account.roles, account.id);
    if (account.id === state.selectedAccountId) row.classList.add("selected-row");
    const actionCell = node("td");
    const actionGroup = node("div", "resource-actions");
    actionGroup.append(editForm, recordActionButton("Delete", "account.delete", { accountId: account.id },
      `Permanently delete account ${account.nickname || account.id}? Its linked identities and roles will be removed.`,
      "quiet-button small-button destructive-button"));
    actionCell.append(actionGroup);
    row.append(idCell, nicknameCell, rolesCell, actionCell);
    return row;
  }));
  if (state.resourceDrafts.has("account")) accountsElement.append(createAccountDraftRow());
  renderAccountDetail(state.accountRows.find(account => account.id === state.selectedAccountId));
}

function renderAccountAssociations(container, associations, accountId) {
  const list = node("div", "association-list");
  associations.forEach(association => {
    const label = `${association.scope}/${association.roleId}`;
    const fields = { accountId, scope: association.scope, roleId: association.roleId };
    const removeButton = recordActionButton(label, "role.revoke", fields, `Remove ${label} from this account?`,
      "role-chip association-chip");
    removeButton.setAttribute("aria-label", `Remove ${label}`);
    list.append(removeButton);
  });
  const addButton = node("button", "quiet-button association-add", "+");
  addButton.type = "button";
  addButton.dataset.addAssociation = "role";
  addButton.dataset.accountId = accountId;
  addButton.setAttribute("aria-label", "Add role");
  list.append(addButton);
  container.append(list);
}

function createAccountDraftRow() {
  const row = node("tr", "draft-row");
  const idCell = node("td", "muted", "New account");
  const nicknameCell = node("td");
  const rolesCell = node("td", "muted", "Add after creating");
  const actionCell = node("td");
  const actionGroup = node("div", "resource-actions");
  const form = resourceEditForm("account.create", {});
  form.dataset.draftKind = "account";
  form.querySelector("button[type=submit]").textContent = "Create";
  nicknameCell.append(resourceEditInput(form.id, "nickname", "", "Nickname", { maxLength: 32 }));
  actionGroup.append(form, draftCancelButton("account"));
  actionCell.append(actionGroup);
  row.append(idCell, nicknameCell, rolesCell, actionCell);
  return row;
}

export function renderAccountLinks(data) {
  renderPlatformAccountLinks(discordAccountLinksElement, data.accounts, "discord");
  renderPlatformAccountLinks(minecraftAccountLinksElement, data.accounts, "minecraft");
}

function renderPlatformAccountLinks(container, accounts, platform) {
  const linkedAccounts = accounts.flatMap(account => account.links
    .filter(link => link.platform === platform)
    .map(link => ({ account, link })));
  const platformName = platform === "discord" ? "Discord" : "Minecraft";
  const draftKind = `account-link-${platform}`;
  const rows = linkedAccounts.map(({ account, link }) => {
    const row = node("tr");
    row.append(node("td", "account-id", account.id), node("td", "", account.nickname || "—"));
    const identityCell = node("td", "account-link-id-cell");
    identityCell.append(node("span", "identity", link.externalId));
    if (platform === "discord") {
      row.append(identityCell);
    } else {
      row.append(node("td", "muted", "Not stored"), identityCell);
    }
    const actionCell = node("td");
    const actionGroup = node("div", "resource-actions");
    actionGroup.append(recordActionButton("Unlink", "account.unlink", {
      accountId: account.id, platform, externalId: link.externalId
    }, `Remove ${platformName} identity ${link.externalId} from account ${account.id}?`,
    "quiet-button small-button"));
    actionCell.append(actionGroup);
    row.append(actionCell);
    return row;
  });
  if (!linkedAccounts.length && !state.resourceDrafts.has(draftKind)) {
    const row = node("tr");
    const cell = node("td", "muted", `No ${platformName} links configured.`);
    cell.colSpan = platform === "discord" ? 4 : 5;
    row.append(cell);
    rows.push(row);
  }
  if (state.resourceDrafts.has(draftKind)) rows.push(createAccountLinkDraftRow(accounts, platform));
  container.replaceChildren(...rows);
}

function createAccountLinkDraftRow(accounts, platform) {
  const row = node("tr", "draft-row");
  const accountCell = node("td");
  const nicknameCell = node("td", "muted", "—");
  const form = resourceEditForm("account.link", { platform });
  const draftKind = `account-link-${platform}`;
  form.dataset.draftKind = draftKind;
  if (platform === "minecraft") form.dataset.minecraftLinkDraft = "true";
  form.querySelector("button[type=submit]").textContent = "Create";

  const accountSelect = document.createElement("select");
  accountSelect.name = "accountId";
  accountSelect.required = true;
  accountSelect.setAttribute("form", form.id);
  accountSelect.setAttribute("aria-label", "Baseline account");
  accountSelect.className = "resource-edit-input";
  const placeholder = document.createElement("option");
  placeholder.value = "";
  placeholder.textContent = "Select account";
  accountSelect.append(placeholder);
  accounts.forEach(account => {
    const option = document.createElement("option");
    option.value = account.id;
    option.textContent = `${account.nickname || "Unnamed"} (${account.id})`;
    accountSelect.append(option);
  });
  accountSelect.addEventListener("change", () => {
    const account = accounts.find(candidate => candidate.id === accountSelect.value);
    nicknameCell.textContent = account?.nickname || "—";
  });
  accountCell.append(accountSelect);

  const externalIdCell = node("td");
  const externalIdPattern = platform === "discord" ? "[0-9]{1,24}"
    : "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
  const externalIdLabel = platform === "discord" ? "Discord user ID" : "Minecraft UUID";
  const externalIdInput = resourceEditInput(form.id, "externalId", "", externalIdLabel, {
    maxLength: platform === "discord" ? 24 : 36,
    pattern: externalIdPattern
  });
  externalIdCell.append(externalIdInput);

  const actionCell = node("td");
  const actionGroup = node("div", "resource-actions");
  actionGroup.append(form, draftCancelButton(draftKind));
  actionCell.append(actionGroup);
  if (platform === "discord") {
    externalIdInput.required = true;
    row.append(accountCell, nicknameCell, externalIdCell, actionCell);
  } else {
    const usernameCell = node("td");
    const usernameInput = resourceEditInput(form.id, "minecraftUsername", "", "Minecraft username", {
      minLength: 3, maxLength: 16, pattern: "[A-Za-z0-9_]{3,16}"
    });
    usernameCell.append(usernameInput);
    const updateRequirements = () => updateMinecraftLinkRequirements(usernameInput, externalIdInput);
    usernameInput.addEventListener("input", updateRequirements);
    externalIdInput.addEventListener("input", updateRequirements);
    updateRequirements();
    row.append(accountCell, nicknameCell, usernameCell, externalIdCell, actionCell);
  }
  return row;
}

export function updateMinecraftLinkRequirements(usernameInput, uuidInput) {
  const hasUsername = Boolean(usernameInput.value.trim());
  const hasUuid = Boolean(uuidInput.value.trim());
  usernameInput.required = !hasUuid;
  uuidInput.required = !hasUsername;
  usernameInput.setCustomValidity(hasUsername && hasUuid
    ? "Enter either a Minecraft username or UUID, not both." : "");
  uuidInput.setCustomValidity("");
}

export function renderAccountDetail(account) {
  const container = document.querySelector("#account-detail");
  if (!account) {
    container.replaceChildren(node("p", "empty-state", "Choose an account from the directory to view its record."));
    return;
  }
  const createdAt = new Date(account.createdAt);
  const createdText = Number.isNaN(createdAt.getTime()) ? "Unknown" : createdAt.toLocaleString();
  const header = node("div", "record-header");
  header.append(node("h3", "account-id", account.nickname || account.id), node("p", "muted", account.id));
  const facts = node("div", "record-facts");
  facts.append(
    fact("Created", createdText),
    fact("Linked identities", String(account.links.length)),
    fact("Assigned roles", String(account.roles.length))
  );
  const mergeForm = createActionForm("account.merge", "Merge another account", [
    { name: "otherAccountId", label: "Account ID to merge", required: true, list: "account-options" }
  ], "Merge accounts", { accountId: account.id });
  container.replaceChildren(header, facts, mergeForm);
}

function fact(label, value) {
  const item = node("div", "fact");
  item.append(node("span", "muted", label), node("strong", "", value));
  return item;
}