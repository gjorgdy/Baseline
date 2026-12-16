let viewerMode = false;

const MUTATION_BUTTON_SELECTOR = [
  "button[data-create-resource]",
  "button.record-action",
  "button[data-add-association]",
  "button[data-merge-account-id]",
  "button[data-cancel-draft]",
  "button[data-action]",
  ".resource-edit-form button",
  ".action-form button[type=submit]"
].join(", ");

const EDITABLE_CONTROL_SELECTOR = [
  ".resource-edit-input",
  ".resource-edit-form input:not([type=hidden])",
  ".resource-edit-form select",
  ".resource-edit-form textarea",
  ".action-form input:not([type=hidden])",
  ".action-form select",
  ".action-form textarea"
].join(", ");
const relayTrafficLink = document.querySelector('[data-view-target="traffic"]');
const relayTrafficView = document.querySelector("#view-traffic");

export function initializeViewerMode() {
  const isOidc = document.documentElement.dataset.authMode === "oidc";
  const toggle = document.querySelector("#viewer-mode-toggle");
  viewerMode = isOidc
    ? document.documentElement.dataset.viewerMode === "true"
    : toggle?.getAttribute("aria-pressed") === "true";
  applyViewerMode();

  toggle?.addEventListener("click", () => {
    setViewerMode(!viewerMode);
  });

  const observer = new MutationObserver(applyViewerMode);
  observer.observe(document.querySelector("#app") || document.body, { childList: true, subtree: true });
}

export function isViewerMode() {
  return viewerMode;
}

function setViewerMode(enabled) {
  viewerMode = enabled;
  applyViewerMode();
  window.dispatchEvent(new CustomEvent("viewer-mode-changed", { detail: { enabled } }));
}

function applyViewerMode() {
  document.body.classList.toggle("viewer-mode", viewerMode);
  document.documentElement.dataset.viewerMode = String(viewerMode);
  if (relayTrafficLink) relayTrafficLink.hidden = viewerMode;
  if (relayTrafficView) {
    relayTrafficView.hidden = viewerMode || !relayTrafficView.classList.contains("active");
  }

  const toggle = document.querySelector("#viewer-mode-toggle");
  if (toggle) {
    toggle.setAttribute("aria-pressed", String(viewerMode));
    const label = `Viewer mode: ${viewerMode ? "On" : "Off"}`;
    if (toggle.textContent !== label) toggle.textContent = label;
  }

  const role = document.querySelector("#access-role");
  if (role) {
    const label = viewerMode ? "Viewer" : "Administrator";
    if (role.textContent !== label) role.textContent = label;
  }

  document.querySelectorAll(MUTATION_BUTTON_SELECTOR).forEach(button => {
    setViewerDisabledState(button, true);
  });
  document.querySelectorAll(EDITABLE_CONTROL_SELECTOR).forEach(control => {
    setViewerDisabledState(control);
  });
}

function setViewerDisabledState(control, hideInViewerMode = false) {
  if (viewerMode) {
    if (control.dataset.viewerModeOriginalDisabled === undefined) {
      control.dataset.viewerModeOriginalDisabled = String(control.disabled);
    }
    control.disabled = true;

    if (hideInViewerMode) {
      if (control.dataset.viewerModeOriginalHidden === undefined) {
        control.dataset.viewerModeOriginalHidden = String(control.hidden);
      }
      control.hidden = true;
    }
    return;
  }

  if (control.dataset.viewerModeOriginalDisabled !== undefined) {
    control.disabled = control.dataset.viewerModeOriginalDisabled === "true";
    delete control.dataset.viewerModeOriginalDisabled;
  }
  if (hideInViewerMode && control.dataset.viewerModeOriginalHidden !== undefined) {
    control.hidden = control.dataset.viewerModeOriginalHidden === "true";
    delete control.dataset.viewerModeOriginalHidden;
  }
}