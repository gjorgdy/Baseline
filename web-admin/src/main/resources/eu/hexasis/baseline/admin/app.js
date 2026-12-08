const statsElement = document.querySelector("#stats");
const accountsElement = document.querySelector("#accounts");
const serversElement = document.querySelector("#servers");
const rolesElement = document.querySelector("#roles");
const filterElement = document.querySelector("#account-filter");
const actionLogElement = document.querySelector("#action-log");
const themeSelectElement = document.querySelector("#theme-select");
const themeStylesheetElement = document.querySelector("#theme-stylesheet");
const themeCookieName = "baseline-admin-theme";
const defaultTheme = "blade-runner";
const supportedThemes = new Set([defaultTheme, "minecraft", "cyberpunk-2077", "nineties"]);
const maxActionLogEntries = 5;
let accountRows = [];
let overviewData = null;
let selectedAccountId = null;
let selectedAccountTab = "profile";
let selectedServerId = null;
let selectedRole = null;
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
  if (options.maxLength) input.maxLength = options.maxLength;
  if (options.required) input.required = true;
  if (options.step) input.step = options.step;
  return input;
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
    cell.colSpan = 5;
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
    const linksCell = node("td");
    renderAccountAssociations(linksCell, account.links, "identity", account.id);
    const rolesCell = node("td");
    renderAccountAssociations(rolesCell, account.roles, "role", account.id);
    if (account.id === selectedAccountId) row.classList.add("selected-row");
    const actionCell = node("td");
    actionCell.append(editForm);
    row.append(idCell, nicknameCell, linksCell, rolesCell, actionCell);
    return row;
  }));
  if (resourceDrafts.has("account")) accountsElement.append(createAccountDraftRow());
  renderAccountDetail(accountRows.find(account => account.id === selectedAccountId));
}

function renderAccountAssociations(container, associations, kind, accountId) {
  const list = node("div", "association-list");
  associations.forEach(association => {
    const label = kind === "identity"
      ? `${association.platform}: ${association.externalId}`
      : `${association.scope}/${association.roleId}`;
    const action = kind === "identity" ? "account.unlink" : "role.revoke";
    const fields = kind === "identity"
      ? { accountId, platform: association.platform, externalId: association.externalId }
      : { accountId, scope: association.scope, roleId: association.roleId };
    const removeButton = recordActionButton(label, action, fields, `Remove ${label} from this account?`,
      `${kind === "identity" ? "identity" : "role-chip"} association-chip`);
    removeButton.setAttribute("aria-label", `Remove ${label}`);
    list.append(removeButton);
  });
  if (!associations.length) list.append(node("span", "muted", "None"));
  const addButton = node("button", "quiet-button association-add", "+");
  addButton.type = "button";
  addButton.dataset.addAssociation = kind;
  addButton.dataset.accountId = accountId;
  addButton.setAttribute("aria-label", `Add ${kind === "identity" ? "identity mapping" : "role"}`);
  list.append(addButton);
  container.append(list);
}

function createAccountDraftRow() {
  const row = node("tr", "draft-row");
  const idCell = node("td", "muted", "New account");
  const nicknameCell = node("td");
  const linksCell = node("td", "muted", "Add after creating");
  const rolesCell = node("td", "muted", "Add after creating");
  const actionCell = node("td");
  const form = resourceEditForm("account.create", {});
  form.dataset.draftKind = "account";
  form.querySelector("button[type=submit]").textContent = "Create";
  nicknameCell.append(resourceEditInput(form.id, "nickname", "", "Nickname", { maxLength: 32 }));
  actionCell.append(form, draftCancelButton("account"));
  row.append(idCell, nicknameCell, linksCell, rolesCell, actionCell);
  return row;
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
    nameCell.append(resourceEditInput(editForm.id, "profilePictureUrl", server.profilePictureUrl,
      "Profile picture URL", { type: "url", maxLength: 2048 }));
    const identifierCell = node("td", "account-id");
    const selectButton = node("button", "record-select", server.id);
    selectButton.type = "button";
    selectButton.dataset.serverId = server.id;
    selectButton.setAttribute("aria-pressed", String(server.id === selectedServerId));
    identifierCell.append(selectButton);
    row.append(nameCell, identifierCell);
    const status = node("span", server.online ? "status online" : "status offline", server.online ? "Online" : "Offline");
    const statusCell = node("td");
    statusCell.append(status);
    const actionCell = node("td");
    actionCell.append(editForm);
    actionCell.append(recordActionButton("Reset token", "server.token", { serverId: server.id },
      `Reset the connection token for ${server.name}?`, "quiet-button small-button"));
    row.append(statusCell, actionCell);
    if (server.id === selectedServerId) row.classList.add("selected-row");
    return row;
  });
  if (!servers.length && !resourceDrafts.has("server")) {
    const row = node("tr");
    const cell = node("td", "muted", "No servers have been registered.");
    cell.colSpan = 4;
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
  const form = resourceEditForm("server.register", {});
  form.dataset.draftKind = "server";
  form.querySelector("button[type=submit]").textContent = "Create";
  identifierCell.append(resourceEditInput(form.id, "serverId", "", "Server ID", { required: true }));
  nameCell.append(resourceEditInput(form.id, "displayName", "", "Server display name", {
    maxLength: 128, required: true
  }));
  nameCell.append(resourceEditInput(form.id, "profilePictureUrl", "", "Profile picture URL", {
    type: "url", maxLength: 2048
  }));
  actionCell.append(form, draftCancelButton("server"));
  row.append(nameCell, identifierCell, statusCell, actionCell);
  return row;
}

function renderRoles(data) {
  const assignments = new Map();
  data.accounts.forEach(account => account.roles.forEach(role => {
    const reference = `${role.scope}/${role.roleId}`;
    assignments.set(reference, (assignments.get(reference) || 0) + 1);
  }));
  const discordMappings = new Map(data.discordRoles.map(mapping => [mapping.baselineRole, mapping.discordRoleId]));
  const roleDetails = new Map((data.roleDetails || []).map(role => [`${role.scope}/${role.roleId}`, role]));
  const roles = (data.roles || []).map(reference => ({
    reference,
    assignmentCount: assignments.get(reference) || 0,
    discordId: discordMappings.get(reference),
    details: roleDetails.get(reference)
  }));
  if (!roles.length) {
    if (!resourceDrafts.has("role")) {
      const row = node("tr");
      const cell = node("td", "muted", "No roles have been defined.");
      cell.colSpan = 7;
      row.append(cell);
      rolesElement.replaceChildren(row);
      return;
    }
  }
  const rows = roles.map(role => {
    const row = node("tr");
    const referenceCell = node("td");
    const selectButton = node("button", "record-select", role.reference);
    selectButton.type = "button";
    selectButton.dataset.roleReference = role.reference;
    selectButton.setAttribute("aria-pressed", String(role.reference === selectedRole));
    referenceCell.append(selectButton);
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
    const actionCell = node("td");
    actionCell.append(editForm);
    row.append(referenceCell, nameCell, colorCell, priorityCell, node("td", "", String(role.assignmentCount)),
      node("td", role.discordId ? "account-id" : "muted", role.discordId || "Not linked"), actionCell);
    if (role.reference === selectedRole) row.classList.add("selected-row");
    return row;
  });
  if (resourceDrafts.has("role")) rows.push(createRoleDraftRow());
  rolesElement.replaceChildren(...rows);
}

function createRoleDraftRow() {
  const row = node("tr", "draft-row");
  const referenceCell = node("td");
  const nameCell = node("td");
  const colorCell = node("td");
  const priorityCell = node("td");
  const actionCell = node("td");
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
  actionCell.append(form, draftCancelButton("role"));
  row.append(referenceCell, nameCell, colorCell, priorityCell, node("td", "muted", "0"),
    node("td", "muted", "Not linked"), actionCell);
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
  const links = node("div", "detail-section");
  links.append(node("h3", "section-title", "Linked identities"));
  if (!account.links.length) links.append(node("p", "muted", "No identities linked."));
  account.links.forEach(link => {
    const item = node("div", "detail-row");
    item.append(node("span", "identity", `${link.platform}: ${link.externalId}`),
      recordActionButton("Unlink", "account.unlink", {
        accountId: account.id,
        platform: link.platform,
        externalId: link.externalId
      }, `Unlink ${link.platform} identity ${link.externalId}?`));
    links.append(item);
  });
  const roles = node("div", "detail-section");
  roles.append(node("h3", "section-title", "Assigned roles"));
  if (!account.roles.length) roles.append(node("p", "muted", "No roles assigned."));
  account.roles.forEach(role => {
    const item = node("div", "detail-row");
    item.append(node("span", "role-chip", `${role.scope}/${role.roleId}`),
      recordActionButton("Revoke", "role.revoke", {
        accountId: account.id,
        scope: role.scope,
        roleId: role.roleId
      }, `Revoke ${role.scope}/${role.roleId} from this account?`));
    roles.append(item);
  });
  const profileActions = node("div", "account-actions-grid");
  profileActions.append(node("p", "muted", "Edit the nickname directly in the account list."));
  const identityActions = node("div", "account-actions-grid");
  identityActions.append(createActionForm("account.link", "Link identity", [
    { name: "platform", label: "Platform", type: "select", options: ["minecraft", "discord"] },
    { name: "externalId", label: "External ID", required: true }
  ], "Link identity", { accountId: account.id }));
  const roleActions = node("div", "account-actions-grid");
  roleActions.append(createActionForm("role.grant", "Grant role", [
    { name: "scope", label: "Scope", value: "*", required: true, list: "scope-options" },
    { name: "roleId", label: "Role ID", required: true }
  ], "Grant role", { accountId: account.id }));
  const advancedActions = node("div", "account-actions-grid");
  advancedActions.append(
    createActionForm("account.merge", "Merge another account", [
      { name: "otherAccountId", label: "Account ID to merge", required: true, list: "account-options" }
    ], "Merge accounts", { accountId: account.id }),
    recordActionButton("Show account report", "account.show", { accountId: account.id }, null, "quiet-button")
  );

  const accountTabs = node("div", "account-tabs");
  accountTabs.setAttribute("role", "tablist");
  accountTabs.setAttribute("aria-label", "Account actions");
  const panels = node("div", "account-tab-panels");
  [
    ["profile", "Profile", profileActions],
    ["identities", "Identities", [links, identityActions]],
    ["roles", "Roles", [roles, roleActions]],
    ["advanced", "Advanced", advancedActions]
  ].forEach(([tabId, label, content]) => {
    const active = tabId === selectedAccountTab;
    const tab = node("button", active ? "account-tab active" : "account-tab", label);
    tab.type = "button";
    tab.id = `account-tab-${tabId}`;
    tab.dataset.accountTab = tabId;
    tab.setAttribute("role", "tab");
    tab.setAttribute("aria-controls", `account-panel-${tabId}`);
    tab.setAttribute("aria-selected", String(active));
    tab.tabIndex = active ? 0 : -1;
    accountTabs.append(tab);

    const panel = node("section", "account-tab-panel");
    panel.id = `account-panel-${tabId}`;
    panel.setAttribute("role", "tabpanel");
    panel.setAttribute("aria-labelledby", tab.id);
    panel.tabIndex = 0;
    panel.hidden = !active;
    panel.append(...(Array.isArray(content) ? content : [content]));
    panels.append(panel);
  });
  container.replaceChildren(header, facts, accountTabs, panels);
}

function selectAccountTab(tabId, focusTab = false) {
  selectedAccountTab = tabId;
  renderAccounts();
  if (focusTab) document.querySelector(`#account-tab-${tabId}`)?.focus();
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
      { name: "scope", label: "Scope", value: "*", required: true, list: "scope-options" },
      { name: "roleId", label: "Role ID", required: true, list: "role-options" }
    ], "Add role", { accountId });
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

function renderActionChoices(data) {
  const serverIds = data.servers.map(server => server.id);
  const connectedServerNames = data.servers.filter(server => server.online).map(server => server.name);
  const globalChannel = data.globalChannel || "baseline/general";
  const generalName = globalChannel.substring(globalChannel.indexOf("/") + 1);
  populateDatalist("server-options", serverIds);
  populateDatalist("account-options", data.accounts.map(account => account.id));
  populateDatalist("scope-options", ["*", ...serverIds]);
  populateDatalist("chat-channel-options", ["global", globalChannel,
    ...serverIds.flatMap(serverId => [serverId, `${serverId}/${generalName}`]), ...connectedServerNames]);
  populateDatalist("channel-options", [globalChannel,
    ...serverIds.map(serverId => `${serverId}/${generalName}`)]);
  populateDatalist("role-options", data.roles || []);
}

function renderOverview(data) {
  overviewData = data;
  accountRows = data.accounts;
  document.querySelector("#account-count").textContent = String(data.accounts.length);
  document.querySelector("#server-count").textContent = String(data.servers.length);
  document.querySelector("#role-count").textContent = String((data.roles || []).length);
  renderStats(data.statistics, { accounts: accountRows.length });
  renderAccounts();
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
    const unlink = recordActionButton("Unlink", unlinkAction, { [sourceKey]: mapping[sourceKey] },
      `Remove the mapping for ${mapping[sourceKey]}?`);
    actionCell.append(editForm, unlink);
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
    const form = resourceEditForm(editAction, {});
    form.dataset.draftKind = draftKind;
    form.querySelector("button[type=submit]").textContent = "Create";
    sourceCell.append(resourceEditInput(form.id, sourceKey, "", sourceKey === "baselineChannel"
      ? "Baseline channel" : "Baseline role", {
      required: true, list: sourceKey === "baselineChannel" ? "channel-options" : "role-options"
    }));
    destinationCell.append(resourceEditInput(form.id, destinationKey, "",
      destinationKey === "discordChannelId" ? "Discord channel ID" : "Discord role ID", { required: true }));
    actionCell.append(form, draftCancelButton(draftKind));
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
  if (kind === "server") renderServers(overviewData.servers);
  if (kind === "role") renderRoles(overviewData);
  if (kind === "channel-mapping" || kind === "role-mapping") renderDiscordMappings(overviewData);
  document.querySelector(`[data-draft-kind="${kind}"] input:not([type=hidden])`)?.focus();
}

function cancelResourceDraft(kind) {
  resourceDrafts.delete(kind);
  if (kind === "account") renderAccounts();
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
    showToast("Changes saved");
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
  selectedAccountTab = "profile";
  renderAccounts();
});
document.querySelector("#account-detail").addEventListener("click", event => {
  const tab = event.target.closest("[data-account-tab]");
  if (!tab) return;
  selectAccountTab(tab.dataset.accountTab, true);
});
document.querySelector("#account-detail").addEventListener("keydown", event => {
  const currentTab = event.target.closest('[role="tab"]');
  if (!currentTab || !["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) return;
  const tabs = [...document.querySelectorAll("#account-detail [role='tab']")];
  const currentIndex = tabs.indexOf(currentTab);
  const nextIndex = event.key === "Home" ? 0 : event.key === "End" ? tabs.length - 1
    : (currentIndex + (event.key === "ArrowRight" ? 1 : -1) + tabs.length) % tabs.length;
  event.preventDefault();
  selectAccountTab(tabs[nextIndex].dataset.accountTab, true);
});
serversElement.addEventListener("click", event => {
  const button = event.target.closest("[data-server-id]");
  if (!button) return;
  selectedServerId = button.dataset.serverId;
  renderServers(overviewData.servers);
});
rolesElement.addEventListener("click", event => {
  const button = event.target.closest("[data-role-reference]");
  if (!button) return;
  selectedRole = button.dataset.roleReference;
  renderRoles(overviewData);
  const slash = selectedRole.lastIndexOf("/");
  const scope = selectedRole.slice(0, slash);
  const roleId = selectedRole.slice(slash + 1);
  document.querySelector('[data-action="discord.role.parent"] [name="childRole"]').value = selectedRole;
  document.querySelector('[data-action="discord.role.parentUnlink"] [name="childRole"]').value = selectedRole;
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
  const action = form.dataset.emptyAction && !fields.nickname.trim() ? form.dataset.emptyAction : form.dataset.action;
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
