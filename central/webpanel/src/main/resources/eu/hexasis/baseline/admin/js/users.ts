import { state } from "./state.js";
import {
  draftCancelButton,
  node,
  recordActionButton,
  resourceEditForm,
  resourceEditInput
} from "./dom.js";
import { roleColorForDisplay } from "./role-colors.js";

const accountsElement = document.querySelector("#accounts");

export function renderAccounts() {
  if (!state.accountRows.length) {
    const row = node("tr");
    const cell = node("td", "muted", "No users have been created.");
    cell.colSpan = 6;
    row.append(cell);
    const rows = [row];
    if (state.resourceDrafts.has("account")) rows.push(createAccountDraftRow());
    accountsElement.replaceChildren(...rows);
    return;
  }
  accountsElement.replaceChildren(...state.accountRows.map(account => {
    const row = node("tr");
    row.dataset.accountId = account.id;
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
    const linksCell = node("td", "account-links-cell");
    linksCell.append(node("span", "account-link-count", String(account.links.length)),
      createAccountLinksNavigationButton(account));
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
    row.append(idCell, nicknameCell, linksCell, rolesCell, createdCell, actionCell);
    return row;
  }));
  if (state.resourceDrafts.has("account")) accountsElement.append(createAccountDraftRow());
}

function renderAccountAssociations(container, associations, accountId) {
  const list = node("div", "association-list");
  let row = createAssociationRow(list);
  associations.forEach(association => {
    if (row.children.length === 4) row = createAssociationRow(list);
    const label = `${association.scope}/${association.roleId}`;
    const fields = { accountId, scope: association.scope, roleId: association.roleId };
    const removeButton = recordActionButton(label, "role.revoke", fields, `Remove ${label} from this account?`,
      "role-chip association-chip");
    const color = roleColorForDisplay(association.color);
    removeButton.style.color = color;
    removeButton.style.borderColor = color;
    removeButton.setAttribute("aria-label", `Remove ${label}`);
    row.append(removeButton);
  });
  const addButton = node("button", "quiet-button association-add", "+");
  addButton.type = "button";
  addButton.dataset.addAssociation = "role";
  addButton.dataset.accountId = accountId;
  addButton.setAttribute("aria-label", "Add role");
  if (row.children.length === 4) row = createAssociationRow(list);
  row.append(addButton);
  container.append(list);
}

function createAssociationRow(list) {
  const row = node("div", "association-row");
  list.append(row);
  return row;
}

function createAccountDraftRow() {
  const row = node("tr", "draft-row");
  const idCell = node("td", "muted", "New user");
  const nicknameCell = node("td");
  const linksCell = node("td", "muted", "0");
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
  row.append(idCell, nicknameCell, linksCell, rolesCell, createdCell, actionCell);
  return row;
}

function createAccountLinksNavigationButton(account) {
  const button = node("button", "account-links-button");
  button.type = "button";
  button.dataset.accountView = "links";
  button.dataset.accountId = account.id;
  button.setAttribute("aria-label", `View links for ${account.nickname || account.id}`);
  button.title = `View links for ${account.nickname || account.id}`;
  const icon = document.createElementNS("http://www.w3.org/2000/svg", "svg");
  icon.setAttribute("viewBox", "0 0 24 24");
  icon.setAttribute("width", "16");
  icon.setAttribute("height", "16");
  icon.setAttribute("aria-hidden", "true");
  const path = document.createElementNS("http://www.w3.org/2000/svg", "path");
  path.setAttribute("d", "M14 4h6v6M20 4 11 13M18 13v6a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h6");
  path.setAttribute("fill", "none");
  path.setAttribute("stroke", "currentColor");
  path.setAttribute("stroke-width", "2.25");
  path.setAttribute("stroke-linecap", "round");
  path.setAttribute("stroke-linejoin", "round");
  icon.append(path);
  button.append(icon);
  return button;
}