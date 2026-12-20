import { node } from "./dom.js";

const auditEntries = document.querySelector("#audit-entries");
const auditStatus = document.querySelector("#audit-status");

function placeholderRow(message) {
  const row = node("tr");
  const cell = node("td", "muted", message);
  cell.colSpan = 6;
  row.append(cell);
  return row;
}

function formatTarget(target) {
  if (!target) return "—";
  try {
    const values = JSON.parse(target);
    return Object.entries(values).map(([name, value]) => `${name}: ${value}`).join(", ") || "—";
  } catch {
    return target;
  }
}

function auditRow(entry) {
  const row = node("tr");
  const occurredAt = new Date(entry.occurredAt);
  row.append(
    node("td", "", Number.isNaN(occurredAt.getTime()) ? entry.occurredAt || "—" : occurredAt.toLocaleString()),
    node("td", "", entry.action || "—"),
    node("td", "", formatTarget(entry.target)),
    node("td", "", entry.outcome === "success" ? "Succeeded" : "Failed"),
    node("td", "", entry.operatorIdentity || "Unauthenticated"),
    node("td", "", entry.sourceAddress || "—")
  );
  return row;
}

async function refreshAuditLog() {
  if (!auditEntries || !auditStatus) return;
  auditStatus.textContent = "Refreshing audit history…";
  try {
    const response = await fetch("/api/audit", { headers: { Accept: "application/json" } });
    if (!response.ok) throw new Error("Audit history could not be loaded");
    const entries = await response.json();
    if (!Array.isArray(entries)) throw new Error("Audit history response was invalid");
    auditEntries.replaceChildren(...(entries.length
      ? entries.map(auditRow)
      : [placeholderRow("No administrative actions recorded.")]));
    auditStatus.textContent = `Showing ${entries.length} recent actions; records are retained for 180 days.`;
  } catch (error) {
    auditEntries.replaceChildren(placeholderRow(error.message));
    auditStatus.textContent = "Audit history is unavailable.";
  }
}

document.addEventListener("baseline-admin-view-changed", event => {
  if (event.detail?.viewName === "audit") refreshAuditLog();
});
document.querySelector("#refresh-audit")?.addEventListener("click", refreshAuditLog);
document.addEventListener("baseline-admin-action-completed", () => {
  if (document.documentElement.dataset.viewerMode !== "true") refreshAuditLog();
});