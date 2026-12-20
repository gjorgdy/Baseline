import { state } from "./state.js";

export function node(tag, className, text) {
  const element = document.createElement(tag);
  if (className) element.className = className;
  if (text !== undefined) element.textContent = text;
  return element;
}

export function resourceEditInput(formId, name, value, label, options = {}) {
  const input = document.createElement("input");
  input.type = options.type || "text";
  input.name = name;
  input.value = value ?? "";
  input.dataset.initialValue = input.value;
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

export function resourceEditSelect(formId, name, value, label, options) {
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
    option.value = typeof optionValue === "string" ? optionValue : optionValue.value;
    option.textContent = typeof optionValue === "string" ? optionValue : optionValue.label;
    select.append(option);
  });
  select.value = value ?? "";
  select.dataset.initialValue = select.value;
  return select;
}

export function resourceEditForm(action, hiddenFields, emptyAction) {
  const form = node("form", "resource-edit-form");
  form.id = `resource-edit-${++state.resourceFormSequence}`;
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

export function draftCancelButton(kind) {
  const button = node("button", "quiet-button small-button", "Cancel");
  button.type = "button";
  button.dataset.cancelDraft = kind;
  return button;
}

export function recordActionButton(label, action, fields, confirmation, className = "quiet-button") {
  const button = node("button", `record-action ${className}`, label);
  button.type = "button";
  button.dataset.action = action;
  button.dataset.fields = JSON.stringify(fields);
  if (confirmation) button.dataset.confirm = confirmation;
  return button;
}

export function createActionForm(action, title, definitions, submitText, hiddenFields = {}) {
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
        option.value = typeof value === "string" ? value : value.value;
        option.textContent = typeof value === "string" ? value : value.label;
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

export function showToast(message) {
  const toast = document.querySelector("#toast");
  toast.textContent = message;
  toast.classList.add("visible");
  window.setTimeout(() => toast.classList.remove("visible"), 2800);
}