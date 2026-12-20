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
const VIEWER_HIDDEN_SELECTOR = "[data-viewer-hide]";
const relayTrafficLink = document.querySelector('[data-view-target="traffic"]');
const relayTrafficView = document.querySelector("#view-traffic");
const actionColumnHeaders = document.querySelectorAll("th[data-actions-column]");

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
  document.querySelectorAll(VIEWER_HIDDEN_SELECTOR).forEach(element => setViewerHiddenState(element, viewerMode));
  applyViewerActionColumns();

  const toggle = document.querySelector("#viewer-mode-toggle");
  if (toggle) {
    toggle.setAttribute("aria-pressed", String(viewerMode));
  }

  const role = document.querySelector("#access-role");
  if (role) {
    const roleLabel = viewerMode ? { abbreviation: "VWR", name: "Viewer" }
      : document.documentElement.dataset.authMode === "oidc"
        ? { abbreviation: "ADM", name: "Administrator" }
        : { abbreviation: "LB", name: "Loopback" };
    if (role.textContent.trim() !== roleLabel.abbreviation) role.textContent = roleLabel.abbreviation;
    role.setAttribute("aria-label", `${roleLabel.name} permission`);
    role.setAttribute("title", `${roleLabel.name} permission`);
  }

  document.querySelectorAll(MUTATION_BUTTON_SELECTOR).forEach(button => {
    setViewerDisabledState(button, !button.classList.contains("role-chip"));
  });
  document.querySelectorAll(EDITABLE_CONTROL_SELECTOR).forEach(control => {
    setViewerDisabledState(control);
  });
}

function applyViewerActionColumns() {
  actionColumnHeaders.forEach(header => {
    header.hidden = viewerMode;
    const columnIndex = Array.from(header.parentElement.cells).indexOf(header);
    const table = header.closest("table");
    table.classList.toggle("viewer-mode-actions-hidden", viewerMode);
    Array.from(table.tBodies).forEach(body => {
      Array.from(body.rows).forEach(row => {
        const spanningCell = Array.from(row.cells).find(cell => cell.hasAttribute("colspan"));
        if (spanningCell) {
          if (viewerMode) {
            if (spanningCell.dataset.viewerModeOriginalColspan === undefined) {
              spanningCell.dataset.viewerModeOriginalColspan = String(spanningCell.colSpan);
            }
            spanningCell.colSpan = Math.max(1, Number(spanningCell.dataset.viewerModeOriginalColspan) - 1);
          } else if (spanningCell.dataset.viewerModeOriginalColspan !== undefined) {
            spanningCell.colSpan = Number(spanningCell.dataset.viewerModeOriginalColspan);
            delete spanningCell.dataset.viewerModeOriginalColspan;
          }
          return;
        }
        const actionCell = row.cells[columnIndex];
        if (actionCell) {
          actionCell.dataset.actionsCell = "true";
          actionCell.hidden = viewerMode;
        }
      });
    });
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

function setViewerHiddenState(element, hideInViewerMode) {
  if (hideInViewerMode) {
    if (element.dataset.viewerModeOriginalHidden === undefined) {
      element.dataset.viewerModeOriginalHidden = String(element.hidden);
    }
    element.hidden = true;
    return;
  }

  if (element.dataset.viewerModeOriginalHidden !== undefined) {
    element.hidden = element.dataset.viewerModeOriginalHidden === "true";
    delete element.dataset.viewerModeOriginalHidden;
  }
}