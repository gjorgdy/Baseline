import { notifyRequestFailure } from "./dom.js";

function publishAuditState(entries, status) {
  document.dispatchEvent(new CustomEvent("baseline-admin-audit-state", {
    detail: { entries, status }
  }));
}

async function refreshAuditLog() {
  publishAuditState([], "Refreshing audit history…");
  try {
    const response = await fetch("/api/audit", { headers: { Accept: "application/json" } });
    if (!response.ok) throw new Error("Audit history could not be loaded");
    const entries = await response.json();
    if (!Array.isArray(entries)) throw new Error("Audit history response was invalid");
    publishAuditState(entries, `Showing ${entries.length} recent actions; records are retained for 180 days.`);
  } catch (error) {
    publishAuditState([], notifyRequestFailure(error, "Audit history is unavailable. Try again shortly."));
  }
}

document.addEventListener("baseline-admin-view-changed", event => {
  if (event.detail?.viewName === "audit") refreshAuditLog();
});
document.addEventListener("baseline-admin-refresh-audit", refreshAuditLog);
document.addEventListener("baseline-admin-action-completed", () => {
  if (document.documentElement.dataset.viewerMode !== "true") refreshAuditLog();
});