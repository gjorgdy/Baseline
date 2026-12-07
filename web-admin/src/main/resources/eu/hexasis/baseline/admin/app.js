const statsElement = document.querySelector("#stats");
const accountsElement = document.querySelector("#accounts");
const serversElement = document.querySelector("#servers");
const mappingsElement = document.querySelector("#mappings");
const filterElement = document.querySelector("#account-filter");
const actionOutputElement = document.querySelector("#action-output");
let accountRows = [];

function node(tag, className, text) {
  const element = document.createElement(tag);
  if (className) element.className = className;
  if (text !== undefined) element.textContent = text;
  return element;
}

function renderStats(stats, counts) {
  const values = [
    ["Accounts", counts.accounts],
    ["Linked accounts", stats.linkedAccounts],
    ["Linked channels", stats.linkedChannels],
    ["Mapped Discord roles", stats.linkedRoles],
    ["Role inheritance", stats.parentRoles]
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
    const cell = node("td", "muted", "No matching accounts.");
    cell.colSpan = 5;
    row.append(cell);
    accountsElement.replaceChildren(row);
    return;
  }
  accountsElement.replaceChildren(...filtered.map(account => {
    const row = node("tr");
    const idCell = node("td");
    idCell.append(node("span", "account-id", account.id));
    const nicknameCell = node("td", "", account.nickname || "—");
    const linksCell = node("td");
    if (account.links.length) account.links.forEach(link => linksCell.append(node("span", "identity", `${link.platform}: ${link.externalId}`)));
    else linksCell.append(node("span", "muted", "None"));
    const rolesCell = node("td");
    if (account.roles.length) account.roles.forEach(role => rolesCell.append(node("span", "role-chip", `${role.scope}/${role.roleId}`)));
    else rolesCell.append(node("span", "muted", "None"));
    const created = new Date(account.createdAt).toLocaleDateString();
    row.append(idCell, nicknameCell, linksCell, rolesCell, node("td", "muted", created));
    return row;
  }));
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
  const globalChannel = data.globalChannel || "baseline/general";
  const generalName = globalChannel.substring(globalChannel.indexOf("/") + 1);
  populateDatalist("server-options", serverIds);
  populateDatalist("scope-options", ["*", ...serverIds]);
  populateDatalist("chat-channel-options", ["global", globalChannel,
    ...serverIds.flatMap(serverId => [serverId, `${serverId}/${generalName}`])]);
  populateDatalist("event-target-options", ["global", globalChannel, ...serverIds]);
  populateDatalist("channel-options", [globalChannel,
    ...serverIds.map(serverId => `${serverId}/${generalName}`)]);
  populateDatalist("role-options", data.roles || []);
}

async function refreshOverview() {
  try {
    const response = await fetch("/api/overview", { headers: { Accept: "application/json" } });
    const data = await response.json();
    if (!response.ok) throw new Error(data.error || "Could not load overview");
    accountRows = data.accounts;
    renderStats(data.statistics, { accounts: accountRows.length });
    renderAccounts();
    renderActionChoices(data);
    renderList(serversElement, data.servers.map(server => [server.name, server.online ? "Online" : "Offline"]), "No servers registered.");
    const mappings = [
      ...data.discordChannels.map(mapping => [mapping.baselineChannel, `#${mapping.discordChannelId}`]),
      ...data.discordRoles.map(mapping => [mapping.baselineRole, mapping.discordRoleId])
    ];
    renderList(mappingsElement, mappings, "No Discord mappings configured.");
  } catch (error) {
    showToast(error.message);
  }
}

function showToast(message) {
  const toast = document.querySelector("#toast");
  toast.textContent = message;
  toast.classList.add("visible");
  window.setTimeout(() => toast.classList.remove("visible"), 2800);
}

filterElement.addEventListener("input", renderAccounts);
document.querySelector("#refresh").addEventListener("click", refreshOverview);
document.querySelectorAll(".action-form").forEach(form => form.addEventListener("submit", async event => {
  event.preventDefault();
  const submitButton = form.querySelector("button[type=submit]");
  actionOutputElement.classList.remove("error");
  actionOutputElement.textContent = "Applying operation…";
  submitButton.disabled = true;
  try {
    const fields = Object.fromEntries(new FormData(form).entries());
    const response = await fetch("/api/action", {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "application/json" },
      body: JSON.stringify({ action: form.dataset.action, fields })
    });
    const result = await response.json();
    if (!response.ok) throw new Error(result.error || "Operation failed");
    actionOutputElement.textContent = result.message || "Operation completed.";
    form.reset();
    await refreshOverview();
  } catch (error) {
    actionOutputElement.classList.add("error");
    actionOutputElement.textContent = error.message;
  } finally {
    submitButton.disabled = false;
  }
}));

refreshOverview();