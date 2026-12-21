function getControlLabel(control) {
  if (control.getAttribute("aria-label")) return control.getAttribute("aria-label");
  const label = control.labels?.[0];
  const labelText = label && Array.from(label.childNodes)
    .filter(child => child.nodeType === Node.TEXT_NODE)
    .map(child => child.textContent.trim())
    .filter(Boolean)
    .join(" ");
  return labelText || control.getAttribute("placeholder") || control.id.replaceAll("-", " ");
}

function removeConfiguredQueryParameters(control) {
  const parameterNames = control.dataset.clearQueryParams?.split(/\s+/).filter(Boolean) || [];
  if (!parameterNames.length) return;

  const query = new URLSearchParams(window.location.search);
  parameterNames.forEach(parameterName => query.delete(parameterName));
  const queryString = query.toString();
  const url = `${window.location.pathname}${queryString ? `?${queryString}` : ""}${window.location.hash}`;
  window.history.replaceState(window.history.state, "", url);
}

function initializeFilterClearButton(control) {
  const wrapper = document.createElement("span");
  wrapper.className = "filter-control-with-clear";
  wrapper.dataset.filterClearControl = "";
  control.before(wrapper);
  wrapper.append(control);

  const button = document.createElement("button");
  button.type = "button";
  button.className = "quiet-button filter-clear-button";
  button.dataset.filterClearButton = "";
  const icon = document.createElementNS("http://www.w3.org/2000/svg", "svg");
  icon.setAttribute("viewBox", "0 0 16 16");
  icon.setAttribute("aria-hidden", "true");
  icon.setAttribute("focusable", "false");
  const cross = document.createElementNS("http://www.w3.org/2000/svg", "path");
  cross.setAttribute("d", "M4 4l8 8M12 4l-8 8");
  cross.setAttribute("fill", "none");
  cross.setAttribute("stroke", "currentColor");
  cross.setAttribute("stroke-width", "1.5");
  cross.setAttribute("stroke-linecap", "round");
  icon.append(cross);
  button.append(icon);
  button.setAttribute("aria-label", `Clear ${getControlLabel(control)}`);
  button.title = button.getAttribute("aria-label");
  wrapper.append(button);

  const clearValue = control.dataset.clearValue ?? "";
  const updateButton = () => {
    button.disabled = control.value === clearValue;
  };
  const notifyFilterChange = () => {
    const eventType = control.type === "search" ? "input" : "change";
    control.dispatchEvent(new Event(eventType, { bubbles: true }));
    updateButton();
  };

  control.addEventListener("input", updateButton);
  control.addEventListener("change", updateButton);
  button.addEventListener("click", () => {
    control.value = clearValue;
    removeConfiguredQueryParameters(control);
    control.dispatchEvent(new Event("filter-clear", { bubbles: true }));
    notifyFilterChange();
    control.focus();
  });
  control.closest("form")?.addEventListener("reset", () => setTimeout(updateButton, 0));
  if (control.tagName === "SELECT") {
    new MutationObserver(updateButton).observe(control, { childList: true });
  }
  updateButton();
}

export function initializeFilterClearButtons(root = document) {
  root.querySelectorAll('input[type="search"], [data-filter-clear]').forEach(control => {
    if (control.hasAttribute("data-svelte-filter-control")) return;
    if (!control.parentElement?.matches(".filter-control-with-clear")) initializeFilterClearButton(control);
  });
}