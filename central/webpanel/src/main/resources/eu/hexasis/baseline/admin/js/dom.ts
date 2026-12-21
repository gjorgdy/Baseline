import { state } from "./state.js";

interface ResourceEditInputOptions {
  type?: string;
  className?: string;
  list?: string;
  minLength?: number;
  maxLength?: number;
  pattern?: string;
  required?: boolean;
  step?: string;
}

interface ActionFormDefinition {
  name: string;
  label: string;
  type?: string;
  value?: string;
  required?: boolean;
  maxLength?: number;
  list?: string;
  options?: Array<string | { value: string; label: string }>;
  placeholder?: string;
}

type ActionFields = Record<string, string | number | boolean | null>;

export function node<Tag extends keyof HTMLElementTagNameMap>(tag: Tag, className = "", text?: string): HTMLElementTagNameMap[Tag] {
  const element = document.createElement(tag);
  if (className) element.className = className;
  if (text !== undefined) element.textContent = text;
  return element;
}

export function resourceEditInput(formId: string, name: string, value: string | null | undefined, label: string,
    options: ResourceEditInputOptions = {}): HTMLInputElement {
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

export function resourceEditSelect(formId: string, name: string, value: string | null | undefined, label: string,
    options: Array<string | { value: string; label: string }>): HTMLSelectElement {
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

export function resourceEditForm(action: string, hiddenFields: Record<string, string>, emptyAction?: string): HTMLFormElement {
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

export function draftCancelButton(kind: string): HTMLButtonElement {
  const button = node("button", "quiet-button small-button", "Cancel");
  button.type = "button";
  button.dataset.cancelDraft = kind;
  return button;
}

export function recordActionButton(label: string, action: string, fields: ActionFields, confirmation?: string,
    className = "quiet-button"): HTMLButtonElement {
  const button = node("button", `record-action ${className}`, label);
  button.type = "button";
  button.dataset.action = action;
  button.dataset.fields = JSON.stringify(fields);
  if (confirmation) button.dataset.confirm = confirmation;
  return button;
}

export function createActionForm(action: string, title: string, definitions: ActionFormDefinition[], submitText: string,
    hiddenFields: Record<string, string> = {}): HTMLFormElement {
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
    let input: HTMLInputElement | HTMLSelectElement;
    if (definition.options) {
      const select = document.createElement("select");
      if (definition.placeholder) {
        const placeholder = document.createElement("option");
        placeholder.value = "";
        placeholder.textContent = definition.placeholder;
        placeholder.disabled = true;
        placeholder.selected = true;
        select.append(placeholder);
      }
      definition.options.forEach(value => {
        const option = document.createElement("option");
        option.value = typeof value === "string" ? value : value.value;
        option.textContent = typeof value === "string" ? value : value.label;
        select.append(option);
      });
      input = select;
    } else {
      input = document.createElement("input");
      input.type = definition.type || "text";
    }
    input.name = definition.name;
    if (definition.value !== undefined) input.value = definition.value;
    if (definition.required) input.required = true;
    if (input instanceof HTMLInputElement) {
      if (definition.maxLength) input.maxLength = definition.maxLength;
      if (definition.list) input.setAttribute("list", definition.list);
    }
    label.append(input);
    form.append(label);
  });
  const button = node("button", "", submitText);
  button.type = "submit";
  form.append(button);
  return form;
}

export function showToast(message: string): void {
  document.dispatchEvent(new CustomEvent("baseline-admin-toast", { detail: { message } }));
}

export function notifyRequestFailure(error: unknown, fallbackMessage: string): string {
  const message = error instanceof TypeError
    ? "The Central server could not be reached. Check your connection and try again."
    : error instanceof SyntaxError
      ? fallbackMessage
      : error instanceof Error && error.message.trim()
        ? error.message
        : fallbackMessage;
  showToast(message);
  return message;
}