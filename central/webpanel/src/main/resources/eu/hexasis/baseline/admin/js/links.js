import { state } from "./state.js";
import {
  draftCancelButton,
  node,
  recordActionButton,
  resourceEditForm,
  resourceEditInput
} from "./dom.js";

const discordAccountLinksElement = document.querySelector("#discord-account-links");
const minecraftAccountLinksElement = document.querySelector("#minecraft-account-links");
const hytaleAccountLinksElement = document.querySelector("#hytale-account-links");
const otherPlatformAccountLinksElement = document.querySelector("#other-platform-account-links");
const linkUserFilterElement = document.querySelector("#link-user-filter");
const linksViewElement = document.querySelector("#view-links");
const recognizedLinkPlatforms = new Set(["discord", "minecraft", "hytale"]);
const platformLabels = { discord: "Discord", minecraft: "Minecraft", hytale: "Hytale" };

linkUserFilterElement.addEventListener("change", () => {
  state.selectedLinkUserId = linkUserFilterElement.value;
  applyLinkAccountFilter();
});

linksViewElement.addEventListener("click", event => {
  const filterButton = event.target.closest("[data-link-filter-account-id]");
  if (!filterButton) return;
  linkUserFilterElement.value = filterButton.dataset.linkFilterAccountId;
  linkUserFilterElement.dispatchEvent(new Event("change", { bubbles: true }));
});

function createAccountUserCell(account) {
  const cell = node("td", "link-user-cell");
  const nickname = node("span", "link-account-nickname", account.nickname || "—");
  nickname.title = account.id;
  const actions = node("span", "link-account-actions");
  actions.append(createAccountActionButton(account, "filter"), createAccountActionButton(account, "accounts"));
  cell.append(nickname, actions);
  return cell;
}

function createAccountActionButton(account, action) {
  const isFilterButton = action === "filter";
  const button = node("button", "link-account-action-button");
  button.type = "button";
  button.setAttribute("aria-label", `${isFilterButton ? "Filter links for" : "Go to user"} ${account.nickname || account.id}`);
  button.title = button.getAttribute("aria-label");
  if (isFilterButton) {
    button.dataset.linkFilterAccountId = account.id;
  } else {
    button.dataset.accountView = action;
    button.dataset.accountId = account.id;
    button.dataset.accountSearch = account.nickname || account.id;
  }

  const icon = document.createElementNS("http://www.w3.org/2000/svg", "svg");
  icon.setAttribute("viewBox", "0 0 24 24");
  icon.setAttribute("aria-hidden", "true");
  const path = document.createElementNS("http://www.w3.org/2000/svg", "path");
  path.setAttribute("d", isFilterButton
    ? "M4 5h16l-6.5 7.5v5L10.5 20v-7.5L4 5z"
    : "M14 4h6v6M20 4 11 13M18 13v6a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h6");
  path.setAttribute("fill", "none");
  path.setAttribute("stroke", "currentColor");
  path.setAttribute("stroke-width", "2");
  path.setAttribute("stroke-linecap", "round");
  path.setAttribute("stroke-linejoin", "round");
  icon.append(path);
  button.append(icon);
  return button;
}

export function renderAccountLinks(data) {
  renderLinkUserFilterOptions(data.accounts);
  renderPlatformAccountLinks(discordAccountLinksElement, data.accounts, "discord");
  renderPlatformAccountLinks(minecraftAccountLinksElement, data.accounts, "minecraft");
  renderPlatformAccountLinks(hytaleAccountLinksElement, data.accounts, "hytale");
  renderOtherPlatformAccountLinks(data.accounts);
  applyLinkAccountFilter();
}

function renderLinkUserFilterOptions(accounts) {
  const selectedAccount = accounts.find(account => account.id === state.selectedLinkUserId);
  const allUsers = document.createElement("option");
  allUsers.value = "";
  allUsers.textContent = "All users";
  const options = [allUsers, ...accounts.map(account => {
    const option = document.createElement("option");
    option.value = account.id;
    option.textContent = `${account.nickname || "Unnamed"} (${account.id})`;
    return option;
  })];
  linkUserFilterElement.replaceChildren(...options);
  if (!selectedAccount) state.selectedLinkUserId = "";
  linkUserFilterElement.value = state.selectedLinkUserId;
}

function applyLinkAccountFilter() {
  const selectedAccountId = state.selectedLinkUserId || "";
  [discordAccountLinksElement, minecraftAccountLinksElement, hytaleAccountLinksElement,
    otherPlatformAccountLinksElement].forEach(container => {
    container.dataset.accountFilterId = selectedAccountId;
    const emptyRow = container.querySelector("[data-link-empty]");
    if (emptyRow) {
      const platform = emptyRow.dataset.platformName;
      emptyRow.cells[0].textContent = selectedAccountId
        ? `No ${platform} links for the selected user.` : `No ${platform} links configured.`;
    }
  });
  document.querySelectorAll("#view-links [data-table-search]").forEach(searchInput => {
    searchInput.dispatchEvent(new Event("input", { bubbles: true }));
  });
}

function renderPlatformAccountLinks(container, accounts, platform) {
  const linkedAccounts = accounts.flatMap(account => account.links
    .filter(link => link.platform === platform)
    .map(link => ({ account, link })));
  const platformName = platformLabels[platform];
  const draftKind = `account-link-${platform}`;
  const rows = linkedAccounts.map(({ account, link }) => {
    const row = node("tr");
    row.dataset.accountId = account.id;
    row.append(createAccountUserCell(account));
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
  rows.push(createLinkEmptyRow(container, platformName));
  if (state.resourceDrafts.has(draftKind)) rows.push(createAccountLinkDraftRow(accounts, platform));
  container.replaceChildren(...rows);
}

function createLinkEmptyRow(container, platformName) {
  const row = node("tr");
  row.dataset.linkEmpty = "true";
  row.dataset.platformName = platformName;
  const cell = node("td", "muted", `No ${platformName} links configured.`);
  cell.colSpan = container.closest("table").tHead.rows[0].cells.length;
  row.append(cell);
  return row;
}

function createAccountLinkDraftRow(accounts, platform) {
  const row = node("tr", "draft-row");
  const userCell = node("td");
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
  accountSelect.title = "Select user";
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
  userCell.append(accountSelect);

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
    row.append(userCell, usernameCell, externalIdCell, actionCell);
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
    row.append(userCell, usernameCell, externalIdCell, actionCell);
  } else {
    externalIdInput.required = true;
    row.append(userCell, usernameCell, externalIdCell, actionCell);
  }
  return row;
}

function renderOtherPlatformAccountLinks(accounts) {
  const linkedAccounts = accounts.flatMap(account => account.links
    .filter(link => !recognizedLinkPlatforms.has(link.platform))
    .map(link => ({ account, link })));
  const rows = linkedAccounts.map(({ account, link }) => {
    const row = node("tr");
    row.dataset.accountId = account.id;
    row.append(createAccountUserCell(account), node("td", "", link.platform));
    const externalIdCell = node("td", "account-link-id-cell");
    externalIdCell.append(node("span", "identity", link.externalId));
    row.append(externalIdCell);
    const actionCell = node("td");
    const actionGroup = node("div", "resource-actions");
    actionGroup.append(recordActionButton("Unlink", "account.unlink", {
      accountId: account.id, platform: link.platform, externalId: link.externalId
    }, `Remove ${link.platform} identity ${link.externalId} from account ${account.id}?`,
    "quiet-button small-button"));
    actionCell.append(actionGroup);
    row.append(actionCell);
    return row;
  });
  rows.push(createLinkEmptyRow(otherPlatformAccountLinksElement, "unofficial platform"));
  if (state.resourceDrafts.has("account-link-unofficial")) {
    rows.push(createUnofficialAccountLinkDraftRow(accounts));
  }
  otherPlatformAccountLinksElement.replaceChildren(...rows);
}

function createUnofficialAccountLinkDraftRow(accounts) {
  const row = node("tr", "draft-row");
  const userCell = node("td");
  const accountSelect = document.createElement("select");
  accountSelect.name = "accountId";
  accountSelect.required = true;
  accountSelect.setAttribute("aria-label", "Account");
  accountSelect.className = "resource-edit-input";
  const form = resourceEditForm("account.link", {});
  const draftKind = "account-link-unofficial";
  form.dataset.draftKind = draftKind;
  form.dataset.unofficialPlatformLinkDraft = "true";
  form.querySelector("button[type=submit]").textContent = "Create";
  accountSelect.setAttribute("form", form.id);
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
  userCell.append(accountSelect);

  const platformCell = node("td");
  const platformInput = resourceEditInput(form.id, "platform", "", "Platform ID", {
    maxLength: 128, pattern: "[a-z0-9]+(-[a-z0-9]+)*", required: true
  });
  platformInput.title = "Use lowercase kebab case, for example: third-party";
  platformCell.append(platformInput);

  const externalIdCell = node("td");
  externalIdCell.append(resourceEditInput(form.id, "externalId", "", "External ID", {
    maxLength: 256, required: true
  }));

  const actionCell = node("td");
  const actionGroup = node("div", "resource-actions");
  actionGroup.append(form, draftCancelButton(draftKind));
  actionCell.append(actionGroup);
  row.append(userCell, platformCell, externalIdCell, actionCell);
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
