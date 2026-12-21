let viewerMode = false;

export function initializeViewerMode() {
  const isOidc = document.documentElement.dataset.authMode === "oidc";
  viewerMode = document.documentElement.dataset.viewerMode === "true";
  document.body.classList.toggle("viewer-mode", viewerMode);
  if (!isOidc) {
    document.addEventListener("baseline-admin-toggle-viewer-mode", () => setViewerMode(!viewerMode));
  }
}

export function isViewerMode() {
  return viewerMode;
}

function setViewerMode(enabled) {
  viewerMode = enabled;
  document.documentElement.dataset.viewerMode = String(viewerMode);
  document.body.classList.toggle("viewer-mode", viewerMode);
  window.dispatchEvent(new CustomEvent("viewer-mode-changed", { detail: { enabled } }));
}