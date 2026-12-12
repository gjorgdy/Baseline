import { node } from "./dom.js";

const MAX_VISIBLE_EVENTS = 200;
const trafficList = document.querySelector("#relay-traffic-list");
const trafficStatus = document.querySelector("#relay-traffic-status");
const detailMeta = document.querySelector("#relay-traffic-detail-meta");
const detailData = document.querySelector("#relay-traffic-details");
let events = [];
let selectedEventId = null;

function eventId(event, index) {
  return String(event.id ?? `${event.timestamp}-${index}`);
}

function selectEvent(event) {
  selectedEventId = String(event.id);
  detailMeta.textContent = `${event.type} · ${event.direction} · ${event.source} · ${event.timestamp}`;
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

  trafficList.replaceChildren(...events.map((event, index) => {
    const item = node("div", "traffic-list-item");
    item.setAttribute("role", "listitem");
    const button = node("button", "traffic-entry");
    const identifier = eventId(event, index);
    button.type = "button";
    button.dataset.trafficId = identifier;
    button.classList.toggle("selected", identifier === selectedEventId);
    button.setAttribute("aria-label", `${event.timestamp}, ${event.type}, ${event.direction}, ${event.source}`);

    const timestamp = node("time", "traffic-timestamp", event.timestamp || "Unknown time");
    if (event.timestamp) timestamp.dateTime = event.timestamp;
    button.append(
      timestamp,
      node("span", "traffic-type", event.type || "Unknown"),
      node("span", "traffic-direction", event.direction || "Unknown"),
      node("span", "traffic-source", event.source || "Unknown source")
    );
    button.addEventListener("click", () => selectEvent(event));
    item.append(button);
    return item;
  }));
  trafficStatus.textContent = `Showing ${events.length} recent relay message${events.length === 1 ? "" : "s"}.`;
}

export function appendRelayTraffic(event) {
  if (!event || typeof event !== "object") return;
  events = [event, ...events].slice(0, MAX_VISIBLE_EVENTS);
  if (selectedEventId !== null && !events.some((entry, index) => eventId(entry, index) === selectedEventId)) {
    selectedEventId = null;
    detailMeta.textContent = "Select a message to inspect its data.";
    detailData.textContent = "";
    detailData.hidden = true;
  }
  renderEvents();
}