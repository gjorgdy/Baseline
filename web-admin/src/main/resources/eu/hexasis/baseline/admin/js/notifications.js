import { node } from "./dom.js";

const actionLogElement = document.querySelector("#action-log");
const maxActionLogEntries = 5;

export function addActionLogEntry(action, message, state) {
  actionLogElement.querySelector(".action-log-empty")?.remove();
  const entry = node("li", "action-log-entry");
  const timestamp = new Date();
  const time = node("time", "action-log-time", timestamp.toLocaleTimeString([], {
    hour: "2-digit", minute: "2-digit"
  }));
  time.dateTime = timestamp.toISOString();
  entry.dataset.state = state;
  entry.append(time, node("strong", "action-log-name", action), node("span", "action-log-message", message));
  actionLogElement.append(entry);
  while (actionLogElement.children.length > maxActionLogEntries) {
    actionLogElement.firstElementChild.remove();
  }
  return entry;
}

export function updateActionLogEntry(entry, message, state) {
  entry.dataset.state = state;
  entry.querySelector(".action-log-message").textContent = message;
}