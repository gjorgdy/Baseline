import { state } from "./state.js";
import {
  draftCancelButton,
  node,
  recordActionButton,
  resourceEditForm,
  resourceEditInput
} from "./dom.js";

const accountsElement = document.querySelector("#accounts");
const discordAccountLinksElement = document.querySelector("#discord-account-links");
const minecraftAccountLinksElement = document.querySelector("#minecraft-account-links");
const hytaleAccountLinksElement = document.querySelector("#hytale-account-links");
const otherPlatformAccountLinksElement = document.querySelector("#other-platform-account-links");
const recognizedLinkPlatforms = new Set(["discord", "minecraft", "hytale"]);
const platformLabels = { discord: "Discord", minecraft: "Minecraft", hytale: "Hytale" };

export function renderAccounts() {
  if (!state.accountRows.length) {
    const row = node("tr");
    const cell = node("td", "muted", "No users have been created.");
    cell.colSpan = 5;
    row.append(cell);
    const rows = [row];
    if (state.resourceDrafts.has("account")) rows.push(createAccountDraftRow());
    accountsElement.replaceChildren(...rows);
    return;
  }
  accountsElement.replaceChildren(...state.accountRows.map(account => {
    const row = node("tr");
    const idCell = node("td", "account-id", account.id);
    const nicknameCell = node("td");
    const editForm = resourceEditForm("account.nickname", { accountId: account.id }, "account.clearNickname");
    nicknameCell.append(resourceEditInput(editForm.id, "nickname", account.nickname, "Nickname", { maxLength: 32 }));
    const createdCell = node("td");
    const createdAt = new Date(account.createdAt);
    const createdTime = node("time", "", Number.isNaN(createdAt.getTime()) ? "Unknown" : createdAt.toLocaleDateString());
    if (!Number.isNaN(createdAt.getTime())) {
      createdTime.dateTime = createdAt.toISOString();
      createdTime.title = createdAt.toLocaleString();
    }
    createdCell.append(createdTime);
    const rolesCell = node("td");
    renderAccountAssociations(rolesCell, account.roles, account.id);
    const actionCell = node("td");
    const actionGroup = node("div", "resource-actions");
    const mergeButton = node("button", "quiet-button small-button", "Merge");
    mergeButton.type = "button";
    mergeButton.dataset.mergeAccountId = account.id;
    mergeButton.disabled = state.accountRows.length < 2;
    if (mergeButton.disabled) mergeButton.title = "At least two users are required to merge.";
    actionGroup.append(editForm, mergeButton, recordActionButton("Delete", "account.delete", { accountId: account.id },
      `Permanently delete account ${account.nickname || account.id}? Its linked identities and roles will be removed.`,
      "quiet-button small-button destructive-button"));
    actionCell.append(actionGroup);
    row.append(idCell, nicknameCell, rolesCell, createdCell, actionCell);
    return row;
  }));
  if (state.resourceDrafts.has("account")) accountsElement.append(createAccountDraftRow());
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
  const idCell = node("td", "muted", "New user");
  const nicknameCell = node("td");
  const createdCell = node("td", "muted", "—");
  const rolesCell = node("td", "muted", "Add after creating");
  const actionCell = node("td");
  const actionGroup = node("div", "resource-actions");
  const form = resourceEditForm("account.create", {});
  form.dataset.draftKind = "account";
  form.querySelector("button[type=submit]").textContent = "Create";
  nicknameCell.append(resourceEditInput(form.id, "nickname", "", "Nickname", { maxLength: 32 }));
  actionGroup.append(form, draftCancelButton("account"));
  actionCell.append(actionGroup);
  row.append(idCell, nicknameCell, rolesCell, createdCell, actionCell);
  return row;
}

export function renderAccountLinks(data) {
  renderPlatformAccountLinks(discordAccountLinksElement, data.accounts, "discord");
  renderPlatformAccountLinks(minecraftAccountLinksElement, data.accounts, "minecraft");
  renderPlatformAccountLinks(hytaleAccountLinksElement, data.accounts, "hytale");
  renderOtherPlatformAccountLinks(data.accounts);
}

function renderPlatformAccountLinks(container, accounts, platform) {
  const linkedAccounts = accounts.flatMap(account => account.links
    .filter(link => link.platform === platform)
    .map(link => ({ account, link })));
  const platformName = platformLabels[platform];
  const draftKind = `account-link-${platform}`;
  const rows = linkedAccounts.map(({ account, link }) => {
    const row = node("tr");
    row.append(node("td", "account-id", account.id), node("td", "", account.nickname || "—"));
    const usernameCell = node("td", link.username ? "" : "muted", link.username || "—");
    const identityCell = node("td", "account-link-id-cell");
    identityCell.append(node("span", "identity", link.externalId));
    row.append(usernameCell, identityCell);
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
    cell.colSpan = 5;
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
  const usernameCell = node("td", "muted", "—");
  const platformName = platformLabels[platform];
  const form = resourceEditForm("account.link", { platform });
  const draftKind = `account-link-${platform}`;
  form.dataset.draftKind = draftKind;
  if (platform === "minecraft") form.dataset.minecraftLinkDraft = "true";
  form.querySelector("button[type=submit]").textContent = "Create";

  const accountSelect = document.createElement("select");
  accountSelect.name = "accountId";
  accountSelect.required = true;
  accountSelect.setAttribute("form", form.id);
  accountSelect.setAttribute("aria-label", "Account");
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
  const externalIdLabel = platform === "discord" ? "Discord user ID" : `${platformName} UUID`;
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
    row.append(accountCell, nicknameCell, usernameCell, externalIdCell, actionCell);
  } else if (platform === "minecraft") {
    const usernameInput = resourceEditInput(form.id, "minecraftUsername", "", "Minecraft username", {
      minLength: 3, maxLength: 16, pattern: "[A-Za-z0-9_]{3,16}"
    });
    usernameCell.className = "";
    usernameCell.replaceChildren(usernameInput);
    const updateRequirements = () => updateMinecraftLinkRequirements(usernameInput, externalIdInput);
    usernameInput.addEventListener("input", updateRequirements);
    externalIdInput.addEventListener("input", updateRequirements);
    updateRequirements();
    row.append(accountCell, nicknameCell, usernameCell, externalIdCell, actionCell);
  } else {
    externalIdInput.required = true;
    row.append(accountCell, nicknameCell, usernameCell, externalIdCell, actionCell);
  }
  return row;
}

function renderOtherPlatformAccountLinks(accounts) {
  const linkedAccounts = accounts.flatMap(account => account.links
    .filter(link => !recognizedLinkPlatforms.has(link.platform))
    .map(link => ({ account, link })));
  const rows = linkedAccounts.map(({ account, link }) => {
    const row = node("tr");
    row.append(node("td", "account-id", account.id), node("td", "", link.platform));
    const externalIdCell = node("td", "account-link-id-cell");
    externalIdCell.append(node("span", "identity", link.externalId));
    row.append(externalIdCell);
    return row;
  });
  if (!rows.length) {
    const row = node("tr");
    const cell = node("td", "muted", "No unrecognized platform links configured.");
    cell.colSpan = 3;
    row.append(cell);
    rows.push(row);
  }
  otherPlatformAccountLinksElement.replaceChildren(...rows);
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
