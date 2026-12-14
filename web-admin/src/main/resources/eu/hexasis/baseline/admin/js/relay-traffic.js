import { node } from "./dom.js";

const MAX_VISIBLE_EVENTS = 200;
const trafficList = document.querySelector("#relay-traffic-list");
const trafficStatus = document.querySelector("#relay-traffic-status");
const detailMeta = document.querySelector("#relay-traffic-detail-meta");
const detailData = document.querySelector("#relay-traffic-details");
let events = [];
let selectedEventId = null;
const eventIdentifiers = new WeakMap();
let nextEventIdentifier = 0;

function eventId(event) {
  if (event.id !== undefined && event.id !== null) return String(event.id);
  if (!eventIdentifiers.has(event)) eventIdentifiers.set(event, `relay-${++nextEventIdentifier}`);
  return eventIdentifiers.get(event);
}

function eventSignature(event) {
  const { id, timestamp, ...content } = event;
  return JSON.stringify(content);
}

function groupConsecutiveEvents(orderedEvents) {
  const groups = [];
  for (const event of orderedEvents) {
    const signature = eventSignature(event);
    const previousGroup = groups.at(-1);
    if (previousGroup?.signature === signature) {
      previousGroup.events.push(event);
    } else {
      groups.push({ signature, events: [event] });
    }
  }
  return groups;
}

function selectEvent(event, repeatCount) {
  selectedEventId = eventId(event);
  const repeatDescription = repeatCount > 1 ? ` · ${repeatCount} consecutive similar messages` : "";
  detailMeta.textContent = `${event.type} · ${event.direction} · ${event.source} · ${event.timestamp}${repeatDescription}`;
  detailData.textContent = JSON.stringify(event.data, null, 2);
  detailData.hidden = false;
  renderEvents();
}

function renderEvents() {
  if (events.length === 0) {
    trafficList.replaceChildren(node("p", "empty-state", "Relay messages will appear here as they arrive."));
    trafficStatus.textContent = "Waiting for relay messages…";
    return;
  }

  const groups = groupConsecutiveEvents(events);
  trafficList.replaceChildren(...groups.map(group => {
    const event = group.events[0];
    const repeatCount = group.events.length;
    const item = node("div", "traffic-list-item");
    item.setAttribute("role", "listitem");
    const button = node("button", "traffic-entry");
    const identifier = eventId(event);
    button.type = "button";
    button.dataset.trafficId = identifier;
    button.classList.toggle("selected", group.events.some(entry => eventId(entry) === selectedEventId));
    button.setAttribute("aria-label", `${event.timestamp}, ${event.type}, ${event.direction}, ${event.source}`
      + (repeatCount > 1 ? `, repeated ${repeatCount} consecutive times` : ""));

    const timestamp = node("time", "traffic-timestamp", event.timestamp || "Unknown time");
    if (event.timestamp) timestamp.dateTime = event.timestamp;
    button.append(
      timestamp,
      node("span", "traffic-type", event.type || "Unknown"),
      node("span", "traffic-direction", event.direction || "Unknown"),
      node("span", "traffic-source", event.source || "Unknown source")
    );
    if (repeatCount > 1) {
      button.lastElementChild.append(node("span", "traffic-repeat-count", `×${repeatCount}`));
    }
    button.addEventListener("click", () => selectEvent(event, repeatCount));
    item.append(button);
    return item;
  }));
  trafficStatus.textContent = groups.length === events.length
    ? `Showing ${events.length} recent relay message${events.length === 1 ? "" : "s"}.`
    : `Showing ${events.length} recent relay messages in ${groups.length} entries; consecutive duplicates are grouped.`;
}

export function appendRelayTraffic(event) {
  if (!event || typeof event !== "object") return;
  events = [event, ...events].slice(0, MAX_VISIBLE_EVENTS);
  if (selectedEventId !== null && !events.some(entry => eventId(entry) === selectedEventId)) {
    selectedEventId = null;
    detailMeta.textContent = "Select a message to inspect its data.";
    detailData.textContent = "";
    detailData.hidden = true;
  }
  renderEvents();
}