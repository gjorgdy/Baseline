import { state } from "./state.js";
import { showToast } from "./dom.js";

export function addResourceDraft(kind) {
  if (!state.overviewData) {
    showToast("The resource list is still loading. Try again shortly.");
    return;
  }
  if (state.resourceDrafts.has(kind)) {
    document.querySelector(`[data-draft-kind="${kind}"] input:not([type=hidden])`)?.focus();
    return;
  }
  state.resourceDrafts.add(kind);
  document.dispatchEvent(new CustomEvent(kind.startsWith("account-link-")
    ? "baseline-admin-link-draft-change" : "baseline-admin-resource-draft-change", {
    detail: { kind, visible: true }
  }));
}

export function cancelResourceDraft(kind) {
  state.resourceDrafts.delete(kind);
  document.dispatchEvent(new CustomEvent(kind.startsWith("account-link-")
    ? "baseline-admin-link-draft-change" : "baseline-admin-resource-draft-change", {
    detail: { kind, visible: false }
  }));
}