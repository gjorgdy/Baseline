const statsElement = document.querySelector("#stats");
const accountsElement = document.querySelector("#accounts");
const discordAccountLinksElement = document.querySelector("#discord-account-links");
const minecraftAccountLinksElement = document.querySelector("#minecraft-account-links");
const serversElement = document.querySelector("#servers");
const rolesElement = document.querySelector("#roles");
const filterElement = document.querySelector("#account-filter");
const actionLogElement = document.querySelector("#action-log");
const themeSelectElement = document.querySelector("#theme-select");
const themeStylesheetElement = document.querySelector("#theme-stylesheet");
const themeCookieName = "baseline-admin-theme";
const defaultTheme = "clean-dark";
const supportedThemes = new Set([defaultTheme, "blade-runner", "minecraft", "cyberpunk-2077", "nineties", "clean", "liquid-ass", "future-aero", "ice-cubes", "amoled", "hytale"]);
const maxActionLogEntries = 5;
let accountRows = [];
let overviewData = null;
let selectedAccountId = null;
let selectedServerId = null;
let resourceFormSequence = 0;
const resourceDrafts = new Set();

function node(tag, className, text) {
  const element = document.createElement(tag);
  if (className) element.className = className;
  if (text !== undefined) element.textContent = text;
  return element;
}

function addActionLogEntry(action, message, state) {
  actionLogElement.querySelector(".action-log-empty")?.remove();
  const entry = node("li", "action-log-entry");
  const timestamp = new Date();
  const time = node("time", "action-log-time", timestamp.toLocaleTimeString([], {
    hour: "2-digit", minute: "2-digit"
  }));
  time.dateTime = timestamp.toISOString();
  entry.dataset.state = state;
  entry.append(time, node("strong", "action-log-name", action), node("span", "action-log-message", message));
  actionLogElement.append(entry);
  while (actionLogElement.children.length > maxActionLogEntries) {
    actionLogElement.firstElementChild.remove();
  }
  return entry;
}

function updateActionLogEntry(entry, message, state) {
  entry.dataset.state = state;
  entry.querySelector(".action-log-message").textContent = message;
}

function resourceEditInput(formId, name, value, label, options = {}) {
  const input = document.createElement("input");
  input.type = options.type || "text";
  input.name = name;
  input.value = value ?? "";
  input.setAttribute("form", formId);
  input.setAttribute("aria-label", label);
  input.className = options.className || "resource-edit-input";
  if (options.list) input.setAttribute("list", options.list);
  if (options.minLength) input.minLength = options.minLength;
  if (options.maxLength) input.maxLength = options.maxLength;
  if (options.pattern) input.pattern = options.pattern;
  if (options.required) input.required = true;
  if (options.step) input.step = options.step;
  return input;
}

function resourceEditSelect(formId, name, value, label, options) {
  const select = document.createElement("select");
  select.name = name;
  select.setAttribute("form", formId);
  select.setAttribute("aria-label", label);
  select.className = "resource-edit-input";
  const noneOption = document.createElement("option");
  noneOption.value = "";
  noneOption.textContent = "None";
  select.append(noneOption);
  options.forEach(optionValue => {
    const option = document.createElement("option");
    option.value = optionValue;
    option.textContent = optionValue;
    select.append(option);
  });
  select.value = value ?? "";
  return select;
}

function resourceEditForm(action, hiddenFields, emptyAction) {
  const form = node("form", "resource-edit-form");
  form.id = `resource-edit-${++resourceFormSequence}`;
  form.dataset.action = action;
  if (emptyAction) form.dataset.emptyAction = emptyAction;
  Object.entries(hiddenFields).forEach(([name, value]) => {
    const input = document.createElement("input");
    input.type = "hidden";
    input.name = name;
    input.value = value;
    form.append(input);
  });
  const button = node("button", "small-button", "Save");
  button.type = "submit";
  form.append(button);
  return form;
}

function renderStats(stats, counts) {
  const values = [
    ["Accounts", counts.accounts],
    ["Linked accounts", stats.linkedAccounts ?? 0],
    ["Linked channels", stats.linkedChannels ?? 0],
    ["Mapped Discord roles", stats.linkedRoles ?? 0],
    ["Role inheritance", stats.parentRoles ?? 0]
  ];
  statsElement.replaceChildren(...values.map(([label, value]) => {
    const card = node("div", "stat");
    card.append(node("span", "stat-label", label), node("strong", "stat-value", String(value)));
    return card;
  }));
}

function renderAccounts() {
  const query = filterElement.value.trim().toLowerCase();
  const filtered = accountRows.filter(account =>
    [account.id, account.nickname ?? "", ...account.links.map(link => `${link.platform} ${link.externalId}`)]
      .join(" ").toLowerCase().includes(query));
  if (!filtered.length) {
    const row = node("tr");
    const cell = node("td", "muted", accountRows.length ? "No matching accounts." : "No accounts have been created.");
    cell.colSpan = 4;
    row.append(cell);
    const rows = [row];
    if (resourceDrafts.has("account")) rows.push(createAccountDraftRow());
    accountsElement.replaceChildren(...rows);
    document.querySelector("#account-detail").replaceChildren(node("p", "empty-state", "Choose an account from the directory to view its record."));
    return;
  }
  if (!filtered.some(account => account.id === selectedAccountId)) {
    selectedAccountId = filtered[0].id;
  }
  accountsElement.replaceChildren(...filtered.map(account => {
    const row = node("tr");
    const idCell = node("td");
    const selectButton = node("button", "record-select", account.id);
    selectButton.type = "button";
    selectButton.dataset.accountId = account.id;
    selectButton.setAttribute("aria-pressed", String(account.id === selectedAccountId));
    idCell.append(selectButton);
    const nicknameCell = node("td");
    const editForm = resourceEditForm("account.nickname", { accountId: account.id }, "account.clearNickname");
    nicknameCell.append(resourceEditInput(editForm.id, "nickname", account.nickname, "Nickname", { maxLength: 32 }));
    const rolesCell = node("td");
    renderAccountAssociations(rolesCell, account.roles, account.id);
    if (account.id === selectedAccountId) row.classList.add("selected-row");
    const actionCell = node("td");
    const actionGroup = node("div", "resource-actions");
    actionGroup.append(editForm, recordActionButton("Delete", "account.delete", { accountId: account.id },
      `Permanently delete account ${account.nickname || account.id}? Its linked identities and roles will be removed.`,
      "quiet-button small-button destructive-button"));
    actionCell.append(actionGroup);
    row.append(idCell, nicknameCell, rolesCell, actionCell);
    return row;
  }));
  if (resourceDrafts.has("account")) accountsElement.append(createAccountDraftRow());
  renderAccountDetail(accountRows.find(account => account.id === selectedAccountId));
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

function renderAccountLinks(data) {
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
  if (!linkedAccounts.length && !resourceDrafts.has(draftKind)) {
    const row = node("tr");
    const cell = node("td", "muted", `No ${platformName} links configured.`);
    cell.colSpan = platform === "discord" ? 4 : 5;
    row.append(cell);
    rows.push(row);
  }
  if (resourceDrafts.has(draftKind)) rows.push(createAccountLinkDraftRow(accounts, platform));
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

function updateMinecraftLinkRequirements(usernameInput, uuidInput) {
  const hasUsername = Boolean(usernameInput.value.trim());
  const hasUuid = Boolean(uuidInput.value.trim());
  usernameInput.required = !hasUuid;
  uuidInput.required = !hasUsername;
  usernameInput.setCustomValidity(hasUsername && hasUuid
    ? "Enter either a Minecraft username or UUID, not both." : "");
  uuidInput.setCustomValidity("");
}

function draftCancelButton(kind) {
  const button = node("button", "quiet-button small-button", "Cancel");
  button.type = "button";
  button.dataset.cancelDraft = kind;
  return button;
}

function renderList(container, rows, emptyMessage) {
  if (!rows.length) {
    container.replaceChildren(node("p", "muted", emptyMessage));
    return;
  }
  container.replaceChildren(...rows.map(([name, value]) => {
    const row = node("div", "list-row");
    row.append(node("strong", "", name), node("span", "", value));
    return row;
  }));
}

function renderServers(servers) {
  if (!servers.some(server => server.id === selectedServerId)) selectedServerId = servers[0]?.id || null;
  const rows = servers.map(server => {
    const row = node("tr");
    const nameCell = node("td");
    const editForm = resourceEditForm("server.update", { serverId: server.id });
    nameCell.append(resourceEditInput(editForm.id, "displayName", server.name, "Server display name", {
      maxLength: 128, required: true
    }));
    const profilePictureCell = node("td");
    profilePictureCell.append(resourceEditInput(editForm.id, "profilePictureUrl", server.profilePictureUrl,
      "Profile picture URL", { type: "url", maxLength: 2048 }));
    const identifierCell = node("td", "account-id");
    const selectButton = node("button", "record-select", server.id);
    selectButton.type = "button";
    selectButton.dataset.serverId = server.id;
    selectButton.setAttribute("aria-pressed", String(server.id === selectedServerId));
    identifierCell.append(selectButton);
    row.append(nameCell, profilePictureCell, identifierCell);
    const status = node("span", server.online ? "status online" : "status offline", server.online ? "Online" : "Offline");
    const statusCell = node("td");
    statusCell.append(status);
    const actionCell = node("td");
    const actionGroup = node("div", "server-actions");
    actionGroup.append(editForm);
    actionGroup.append(recordActionButton("Reset token", "server.token", { serverId: server.id },
      `Reset the connection token for ${server.name}?`, "quiet-button small-button"));
    const deleteButton = recordActionButton("Delete", "server.delete", { serverId: server.id },
      `Permanently delete server ${server.name}? Its server-scoped roles and assignments will also be removed.`,
      "quiet-button small-button destructive-button");
    deleteButton.disabled = server.online;
    if (server.online) {
      deleteButton.title = "Disconnect this server before deleting it";
      deleteButton.setAttribute("aria-label", `Delete ${server.name} after disconnecting it`);
    }
    actionGroup.append(deleteButton);
    actionCell.append(actionGroup);
    row.append(statusCell, actionCell);
    if (server.id === selectedServerId) row.classList.add("selected-row");
    return row;
  });
  if (!servers.length && !resourceDrafts.has("server")) {
    const row = node("tr");
    const cell = node("td", "muted", "No servers have been registered.");
    cell.colSpan = 5;
    row.append(cell);
    rows.push(row);
  }
  if (resourceDrafts.has("server")) rows.push(createServerDraftRow());
  serversElement.replaceChildren(...rows);
}

function createServerDraftRow() {
  const row = node("tr", "draft-row");
  const nameCell = node("td");
  const identifierCell = node("td");
  const statusCell = node("td", "muted", "Not connected");
  const actionCell = node("td");
  const actionGroup = node("div", "server-actions");
  const form = resourceEditForm("server.register", {});
  form.dataset.draftKind = "server";
  form.querySelector("button[type=submit]").textContent = "Create";
  identifierCell.append(resourceEditInput(form.id, "serverId", "", "Server ID", { required: true }));
  nameCell.append(resourceEditInput(form.id, "displayName", "", "Server display name", {
    maxLength: 128, required: true
  }));
  actionGroup.append(form, draftCancelButton("server"));
  actionCell.append(actionGroup);
  const profilePictureCell = node("td");
  profilePictureCell.append(resourceEditInput(form.id, "profilePictureUrl", "", "Profile picture URL", {
    type: "url", maxLength: 2048
  }));
  row.append(nameCell, profilePictureCell, identifierCell, statusCell, actionCell);
  return row;
}

function renderRoles(data) {
  const assignments = new Map();
  data.accounts.forEach(account => account.roles.forEach(role => {
    const reference = `${role.scope}/${role.roleId}`;
    assignments.set(reference, (assignments.get(reference) || 0) + 1);
  }));
  const roleDetails = new Map((data.roleDetails || []).map(role => [`${role.scope}/${role.roleId}`, role]));
  const roles = (data.roles || []).map(reference => ({
    reference,
    assignmentCount: assignments.get(reference) || 0,
    details: roleDetails.get(reference)
  }));
  const parentByChild = new Map((data.roleParents || []).map(relation => [relation.childRole, relation.parentRole]));
  renderRoleHierarchy(roles, data.roleParents || []);
  if (!roles.length) {
    if (!resourceDrafts.has("role")) {
      const row = node("tr");
      const cell = node("td", "muted", "No roles have been defined.");
      cell.colSpan = 6;
      row.append(cell);
      rolesElement.replaceChildren(row);
      return;
    }
  }
  const rows = roles.map(role => {
    const row = node("tr");
    const referenceCell = node("td", "", role.reference);
    const [scope, roleId] = role.reference.split("/");
    const details = role.details || {};
    const editForm = resourceEditForm("role.update", { scope, roleId });
    const nameCell = node("td");
    nameCell.append(resourceEditInput(editForm.id, "displayName", details.displayName || roleId,
      "Role display name", { maxLength: 100, required: true }));
    const colorCell = node("td");
    colorCell.append(resourceEditInput(editForm.id, "color", details.color, "Role color", { maxLength: 7 }));
    const priorityCell = node("td");
    priorityCell.append(resourceEditInput(editForm.id, "priority", details.priority ?? 0, "Role priority", {
      type: "number", step: "1", required: true
    }));
    const parentScope = scope;
    const parentOptions = roles.filter(candidate => {
      const candidateScope = candidate.reference.split("/")[0];
      return candidate.reference !== role.reference && (candidateScope === "*" || candidateScope === parentScope);
    }).map(candidate => candidate.reference);
    const parentCell = node("td");
    parentCell.append(resourceEditSelect(editForm.id, "parentRole", parentByChild.get(role.reference),
      "Parent role", parentOptions));
    const actionCell = node("td");
    const actionGroup = node("div", "resource-actions");
    actionGroup.append(editForm, recordActionButton("Delete", "role.delete", { scope, roleId },
      `Permanently delete role ${role.reference}? Its assignments, mappings, and inheritance links will be removed.`,
      "quiet-button small-button destructive-button"));
    actionCell.append(actionGroup);
    row.append(referenceCell, nameCell, colorCell, priorityCell, parentCell, actionCell);
    return row;
  });
  if (resourceDrafts.has("role")) rows.push(createRoleDraftRow());
  rolesElement.replaceChildren(...rows);
}

function renderRoleHierarchy(roles, relations) {
  const hierarchyElement = document.querySelector("#role-hierarchy");
  if (!roles.length) {
    hierarchyElement.replaceChildren(node("p", "empty-state", "No roles have been defined."));
    return;
  }

  const rolesByReference = new Map(roles.map(role => [role.reference, role]));
  const parentByChild = new Map();
  const childrenByParent = new Map();
  relations.forEach(relation => {
    if (!rolesByReference.has(relation.childRole) || !rolesByReference.has(relation.parentRole)) return;
    parentByChild.set(relation.childRole, relation.parentRole);
    const children = childrenByParent.get(relation.parentRole) || [];
    children.push(relation.childRole);
    childrenByParent.set(relation.parentRole, children);
  });
  childrenByParent.forEach(children => children.sort((first, second) => first.localeCompare(second)));

  const tree = node("ul", "role-tree");
  tree.setAttribute("aria-label", "Role inheritance tree");
  const renderedRoles = new Set();
  const appendBranch = root => {
    const pendingRoles = [{ reference: root.reference, list: tree }];
    while (pendingRoles.length) {
      const { reference, list } = pendingRoles.pop();
      if (renderedRoles.has(reference)) continue;
      const role = rolesByReference.get(reference);
      if (!role) continue;
      renderedRoles.add(reference);

      const item = node("li", "role-tree-item");
      const details = role.details || {};
      const roleNode = node("div", "role-tree-node");
      roleNode.append(
        node("strong", "role-tree-name", details.displayName || reference),
        node("span", "role-tree-reference", reference),
        node("span", "role-tree-assignment-count", `${role.assignmentCount} assigned`)
      );
      item.append(roleNode);
      list.append(item);

      const childReferences = childrenByParent.get(reference) || [];
      if (!childReferences.length) continue;
      const childList = node("ul", "role-tree-children");
      item.append(childList);
      for (let index = childReferences.length - 1; index >= 0; index--) {
        pendingRoles.push({ reference: childReferences[index], list: childList });
      }
    }
  };

  roles.filter(role => !parentByChild.has(role.reference)).forEach(appendBranch);
  roles.filter(role => !renderedRoles.has(role.reference)).forEach(appendBranch);
  hierarchyElement.replaceChildren(tree);
}

function createRoleDraftRow() {
  const row = node("tr", "draft-row");
  const referenceCell = node("td");
  const nameCell = node("td");
  const colorCell = node("td");
  const priorityCell = node("td");
  const actionCell = node("td");
  const actionGroup = node("div", "resource-actions");
  const form = resourceEditForm("role.define", {});
  form.dataset.draftKind = "role";
  form.querySelector("button[type=submit]").textContent = "Create";
  referenceCell.append(
    resourceEditInput(form.id, "scope", "*", "Scope", { required: true, list: "scope-options" }),
    resourceEditInput(form.id, "roleId", "", "Role ID", { required: true })
  );
  nameCell.append(resourceEditInput(form.id, "displayName", "", "Role display name", {
    maxLength: 100, required: true
  }));
  colorCell.append(resourceEditInput(form.id, "color", "", "Role color", { maxLength: 7 }));
  priorityCell.append(resourceEditInput(form.id, "priority", "0", "Role priority", {
    type: "number", step: "1", required: true
  }));
  actionGroup.append(form, draftCancelButton("role"));
  actionCell.append(actionGroup);
  row.append(referenceCell, nameCell, colorCell, priorityCell, node("td", "muted", "None"), actionCell);
  return row;
}

function renderAccountDetail(account) {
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

function recordActionButton(label, action, fields, confirmation, className = "quiet-button") {
  const button = node("button", `record-action ${className}`, label);
  button.type = "button";
  button.dataset.action = action;
  button.dataset.fields = JSON.stringify(fields);
  if (confirmation) button.dataset.confirm = confirmation;
  return button;
}

function createActionForm(action, title, definitions, submitText, hiddenFields = {}) {
  const form = node("form", "action-form detail-form");
  form.dataset.action = action;
  Object.entries(hiddenFields).forEach(([name, value]) => {
    const input = document.createElement("input");
    input.type = "hidden";
    input.name = name;
    input.value = value;
    form.append(input);
  });
  form.append(node("h3", "", title));
  definitions.forEach(definition => {
    const label = node("label", "", definition.label);
    let input;
    if (definition.type === "select") {
      input = document.createElement("select");
      if (definition.placeholder) {
        const placeholder = document.createElement("option");
        placeholder.value = "";
        placeholder.textContent = definition.placeholder;
        placeholder.disabled = true;
        placeholder.selected = true;
        input.append(placeholder);
      }
      definition.options.forEach(value => {
        const option = document.createElement("option");
        option.value = value;
        option.textContent = value;
        input.append(option);
      });
    } else {
      input = document.createElement("input");
      input.type = definition.type || "text";
    }
    input.name = definition.name;
    if (definition.value !== undefined) input.value = definition.value;
    if (definition.required) input.required = true;
    if (definition.maxLength) input.maxLength = definition.maxLength;
    if (definition.list) input.setAttribute("list", definition.list);
    label.append(input);
    form.append(label);
  });
  const button = node("button", "", submitText);
  button.type = "submit";
  form.append(button);
  return form;
}

function openAssociationDialog(kind, accountId) {
  const dialog = document.querySelector("#association-dialog");
  const form = kind === "identity"
    ? createActionForm("account.link", "Add identity mapping", [
      { name: "platform", label: "Platform", type: "select", options: ["minecraft", "discord"] },
      { name: "externalId", label: "External ID", required: true }
    ], "Add mapping", { accountId })
    : createActionForm("role.grant", "Add role", [
      { name: "roleReference", label: "Role", type: "select", options: overviewData.roles || [],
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

function populateDatalist(id, values) {
  const datalist = document.querySelector(`#${id}`);
  datalist.replaceChildren(...[...new Set(values)].map(value => {
    const option = document.createElement("option");
    option.value = value;
    return option;
  }));
}

function populateSelectOptions(selector, values, defaultValue, placeholder = null) {
  const options = [...new Set(values)];
  document.querySelectorAll(selector).forEach(select => {
    const selectedValue = options.includes(select.value) ? select.value : defaultValue;
    const optionElements = options.map(value => {
      const option = document.createElement("option");
      option.value = value;
      option.textContent = value;
      return option;
    });
    if (placeholder !== null) {
      const placeholderOption = document.createElement("option");
      placeholderOption.value = "";
      placeholderOption.textContent = placeholder;
      optionElements.unshift(placeholderOption);
    }
    select.replaceChildren(...optionElements);
    select.value = selectedValue;
  });
}

function renderActionChoices(data) {
  const serverIds = data.servers.map(server => server.id);
  const connectedServers = data.servers.filter(server => server.online);
  const connectedServerIds = connectedServers.map(server => server.id);
  const connectedServerNames = connectedServers.map(server => server.name);
  const globalChannel = data.globalChannel || "baseline/general";
  const generalName = globalChannel.substring(globalChannel.indexOf("/") + 1);
  populateDatalist("server-options", serverIds);
  populateDatalist("account-options", data.accounts.map(account => account.id));
  populateDatalist("scope-options", ["*", ...serverIds]);
  populateSelectOptions("#view-operations select[name=channel]", ["global", globalChannel,
    ...connectedServerIds.flatMap(serverId => [serverId, `${serverId}/${generalName}`]), ...connectedServerNames], "global");
  populateDatalist("channel-options", [globalChannel,
    ...serverIds.map(serverId => `${serverId}/${generalName}`)]);
  populateDatalist("role-options", data.roles || []);
}

function renderOverview(data) {
  overviewData = data;
  accountRows = data.accounts;
  document.querySelector("#account-count").textContent = String(data.accounts.length);
  document.querySelector("#account-link-count").textContent = String(data.accounts.reduce(
    (total, account) => total + account.links.length, 0));
  document.querySelector("#server-count").textContent = String(data.servers.length);
  document.querySelector("#role-count").textContent = String((data.roles || []).length);
  document.querySelector("#discord-mapping-count").textContent = String(data.discordChannels.length + data.discordRoles.length);
  renderStats(data.statistics, { accounts: accountRows.length });
  renderAccounts();
  renderAccountLinks(data);
  renderActionChoices(data);
  renderServers(data.servers);
  renderRoles(data);
  renderList(document.querySelector("#overview-servers"), data.servers.map(server => [server.name, server.online ? "Online" : "Offline"]), "No servers registered.");
  const mappings = [
    ...data.discordChannels.map(mapping => [mapping.baselineChannel, `#${mapping.discordChannelId}`]),
    ...data.discordRoles.map(mapping => [mapping.baselineRole, mapping.discordRoleId])
  ];
  renderList(document.querySelector("#overview-mappings"), mappings, "No Discord mappings configured.");
  renderDiscordMappings(data);
}

async function refreshOverview() {
  try {
    const response = await fetch("/api/overview", { headers: { Accept: "application/json" } });
    const data = await response.json();
    if (!response.ok) throw new Error(data.error || "Could not load overview");
    renderOverview(data);
  } catch (error) {
    showToast(error.message);
  }
}

function connectOverviewEvents() {
  const connectionStatus = document.querySelector("#connection-status");
  const events = new EventSource("/api/events");
  events.addEventListener("open", () => {
    connectionStatus.textContent = "Live updates connected";
    connectionStatus.dataset.state = "connected";
  });
  events.addEventListener("overview", event => {
    try {
      renderOverview(JSON.parse(event.data));
      connectionStatus.textContent = "Live updates connected";
      connectionStatus.dataset.state = "connected";
    } catch {
      connectionStatus.textContent = "Update data unavailable";
      connectionStatus.dataset.state = "error";
    }
  });
  events.addEventListener("admin-error", () => {
    connectionStatus.textContent = "Update temporarily unavailable";
    connectionStatus.dataset.state = "error";
  });
  events.addEventListener("error", () => {
    connectionStatus.textContent = "Reconnecting to live updates";
    connectionStatus.dataset.state = "reconnecting";
  });
}

function renderDiscordMappings(data) {
  renderMappingRows(document.querySelector("#channel-mappings"), data.discordChannels,
    "baselineChannel", "discordChannelId", "discord.channel.link", "discord.channel.unlink",
    "No channel mappings configured.");
  renderMappingRows(document.querySelector("#discord-role-mappings"), data.discordRoles,
    "baselineRole", "discordRoleId", "discord.role.link", "discord.role.unlink", "No role mappings configured.");
}

function renderMappingRows(container, mappings, sourceKey, destinationKey, editAction, unlinkAction, emptyMessage) {
  const draftKind = sourceKey === "baselineChannel" ? "channel-mapping" : "role-mapping";
  const rows = mappings.map(mapping => {
    const row = node("tr");
    row.append(node("td", "account-id", mapping[sourceKey]));
    const editForm = resourceEditForm(editAction, { [sourceKey]: mapping[sourceKey] });
    const destinationCell = node("td");
    destinationCell.append(resourceEditInput(editForm.id, destinationKey, mapping[destinationKey],
      destinationKey === "discordChannelId" ? "Discord channel ID" : "Discord role ID", { required: true }));
    const actionCell = node("td");
    const actionGroup = node("div", "resource-actions");
    const unlink = recordActionButton("Unlink", unlinkAction, { [sourceKey]: mapping[sourceKey] },
      `Remove the mapping for ${mapping[sourceKey]}?`, "quiet-button small-button");
    actionGroup.append(editForm, unlink);
    actionCell.append(actionGroup);
    row.append(destinationCell, actionCell);
    return row;
  });
  if (!mappings.length && !resourceDrafts.has(draftKind)) {
    const row = node("tr");
    const cell = node("td", "muted", emptyMessage);
    cell.colSpan = 3;
    row.append(cell);
    rows.push(row);
  }
  if (resourceDrafts.has(draftKind)) {
    const row = node("tr", "draft-row");
    const sourceCell = node("td");
    const destinationCell = node("td");
    const actionCell = node("td");
    const actionGroup = node("div", "resource-actions");
    const form = resourceEditForm(editAction, {});
    form.dataset.draftKind = draftKind;
    form.querySelector("button[type=submit]").textContent = "Create";
    sourceCell.append(resourceEditInput(form.id, sourceKey, "", sourceKey === "baselineChannel"
      ? "Baseline channel" : "Baseline role", {
      required: true, list: sourceKey === "baselineChannel" ? "channel-options" : "role-options"
    }));
    destinationCell.append(resourceEditInput(form.id, destinationKey, "",
      destinationKey === "discordChannelId" ? "Discord channel ID" : "Discord role ID", { required: true }));
    actionGroup.append(form, draftCancelButton(draftKind));
    actionCell.append(actionGroup);
    row.append(sourceCell, destinationCell, actionCell);
    rows.push(row);
  }
  container.replaceChildren(...rows);
}

function addResourceDraft(kind) {
  if (!overviewData) {
    showToast("The resource list is still loading. Try again shortly.");
    return;
  }
  if (resourceDrafts.has(kind)) {
    document.querySelector(`[data-draft-kind="${kind}"] input:not([type=hidden])`)?.focus();
    return;
  }
  resourceDrafts.add(kind);
  if (kind === "account") renderAccounts();
  if (kind.startsWith("account-link-")) renderAccountLinks(overviewData);
  if (kind === "server") renderServers(overviewData.servers);
  if (kind === "role") renderRoles(overviewData);
  if (kind === "channel-mapping" || kind === "role-mapping") renderDiscordMappings(overviewData);
  document.querySelector(`[data-draft-kind="${kind}"] input:not([type=hidden]), [data-draft-kind="${kind}"] select`)?.focus();
}

function cancelResourceDraft(kind) {
  resourceDrafts.delete(kind);
  if (kind === "account") renderAccounts();
  if (kind.startsWith("account-link-")) renderAccountLinks(overviewData);
  if (kind === "server") renderServers(overviewData.servers);
  if (kind === "role") renderRoles(overviewData);
  if (kind === "channel-mapping" || kind === "role-mapping") renderDiscordMappings(overviewData);
}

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

function setTheme(theme, persist = false) {
  const selectedTheme = supportedThemes.has(theme) ? theme : defaultTheme;
  themeStylesheetElement.href = `/${selectedTheme}.css`;
  themeSelectElement.value = selectedTheme;
  if (!persist) return;
  try {
    document.cookie = `${themeCookieName}=${encodeURIComponent(selectedTheme)}; Max-Age=31536000; Path=/; SameSite=Lax`;
  } catch {
    // The selected theme remains active for this page even when storage is unavailable.
  }
}

function initializeTheme() {
  let selectedTheme = defaultTheme;
  try {
    const cookiePrefix = `${themeCookieName}=`;
    const savedThemeCookie = document.cookie.split(";").map(cookie => cookie.trim())
      .find(cookie => cookie.startsWith(cookiePrefix));
    if (savedThemeCookie) {
      const savedTheme = decodeURIComponent(savedThemeCookie.substring(cookiePrefix.length));
      if (supportedThemes.has(savedTheme)) selectedTheme = savedTheme;
    }
  } catch {
    selectedTheme = defaultTheme;
  }
  setTheme(selectedTheme);
  themeSelectElement.addEventListener("change", () => setTheme(themeSelectElement.value, true));
}

async function performAction(action, fields, confirmation, draftKind = null) {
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
    if (action === "account.create") {
      selectedAccountId = result.message.match(/Created account ([0-9a-f-]{36})/i)?.[1] || null;
    }
    if (action === "server.register") selectedServerId = fields.serverId;
    if (draftKind) resourceDrafts.delete(draftKind);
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

function showToast(message) {
  const toast = document.querySelector("#toast");
  toast.textContent = message;
  toast.classList.add("visible");
  window.setTimeout(() => toast.classList.remove("visible"), 2800);
}

filterElement.addEventListener("input", renderAccounts);
initializeTheme();
connectOverviewEvents();
document.querySelectorAll("[data-view-target]").forEach(button => button.addEventListener("click", () => setView(button.dataset.viewTarget)));
document.querySelectorAll("[data-open-view]").forEach(button => button.addEventListener("click", () => setView(button.dataset.openView)));
accountsElement.addEventListener("click", event => {
  const addButton = event.target.closest("[data-add-association]");
  if (addButton) {
    openAssociationDialog(addButton.dataset.addAssociation, addButton.dataset.accountId);
    return;
  }
  const button = event.target.closest("[data-account-id]");
  if (!button) return;
  selectedAccountId = button.dataset.accountId;
  renderAccounts();
});
serversElement.addEventListener("click", event => {
  const button = event.target.closest("[data-server-id]");
  if (!button) return;
  selectedServerId = button.dataset.serverId;
  renderServers(overviewData.servers);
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
  const confirmation = action === "account.merge" ? "Merge the selected account with the entered account? This cannot be undone." : null;
  submitButton.disabled = true;
  try {
    const completed = await performAction(action, fields, confirmation, form.dataset.draftKind);
    if (completed && form.classList.contains("action-form")) form.reset();
    if (completed && form.closest("dialog")) form.closest("dialog").close();
  } finally {
    submitButton.disabled = false;
  }
});
