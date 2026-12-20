import { node } from "./dom.js";

const MAX_VISIBLE_EVENTS = 200;
const PLAYER_CONTAINER_KEYS = new Set(["player", "players", "user", "users"]);
const PLAYER_IDENTITY_KEYS = new Set(["minecraftuuid", "nickname", "playerid", "playername", "playeruuid", "username"]);
const PLAYER_ID_KEYS = new Set(["id", "uuid"]);
const trafficList = document.querySelector("#relay-traffic-list");
const trafficStatus = document.querySelector("#relay-traffic-status");
const detailMeta = document.querySelector("#relay-traffic-detail-meta");
const detailData = document.querySelector("#relay-traffic-details");
const filterForm = document.querySelector("#relay-traffic-filter");
const typeFilter = document.querySelector("#relay-traffic-type-filter");
const serverFilter = document.querySelector("#relay-traffic-server-filter");
const playerFilter = document.querySelector("#relay-traffic-player-filter");
const startFilter = document.querySelector("#relay-traffic-start-filter");
const endFilter = document.querySelector("#relay-traffic-end-filter");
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

function updateEventTypeOptions() {
  const selectedType = typeFilter.value;
  const types = [...new Set(events.map(event => event.type).filter(Boolean))].sort();
  typeFilter.replaceChildren(new Option("All event types", ""),
    ...types.map(type => new Option(type, type)));
  if (types.includes(selectedType)) typeFilter.value = selectedType;
}

function updateEventFilterOptions() {
  updateFilterOptions(serverFilter, "All servers", events.map(event => event.source));
  updateFilterOptions(playerFilter, "All players", events.flatMap(playerFilterValues));
}

function updateFilterOptions(select, emptyOptionLabel, values) {
  const selectedValue = select.value;
  const options = [...new Set(values.filter(value => typeof value === "string" && value.trim()))]
    .sort((first, second) => first.localeCompare(second));
  const optionValues = ["", ...options];
  const currentValues = [...select.options].map(option => option.value);
  if (currentValues.length === optionValues.length
    && currentValues.every((value, index) => value === optionValues[index])) return;

  select.replaceChildren(new Option(emptyOptionLabel, ""),
    ...options.map(value => new Option(value, value)));
  if (options.includes(selectedValue)) select.value = selectedValue;
}

function playerFilterValues(event) {
  const values = new Set();
  const collectValues = (value, parentKey = "") => {
    if (Array.isArray(value)) {
      value.forEach(item => collectValues(item, parentKey));
      return;
    }
    if (!value || typeof value !== "object") return;

    Object.entries(value).forEach(([key, nestedValue]) => {
      const normalizedKey = key.toLowerCase().replace(/[-_]/g, "");
      const isPlayerIdentity = PLAYER_IDENTITY_KEYS.has(normalizedKey)
        || (PLAYER_ID_KEYS.has(normalizedKey) && PLAYER_CONTAINER_KEYS.has(parentKey))
        || PLAYER_CONTAINER_KEYS.has(normalizedKey);
      if (isPlayerIdentity && typeof nestedValue === "string" && nestedValue.trim()) {
        values.add(nestedValue.trim());
      }
      collectValues(nestedValue, normalizedKey);
    });
  };

  collectValues(event.data);
  return [...values];
}

function matchesFilters(event) {
  if (typeFilter.value && event.type !== typeFilter.value) return false;
  const eventData = JSON.stringify(event.data ?? {}).toLowerCase();
  const selectedServer = serverFilter.value.trim().toLowerCase();
  if (selectedServer && !`${event.source ?? ""} ${eventData}`.toLowerCase().includes(selectedServer)) return false;
  const selectedPlayer = playerFilter.value.trim().toLowerCase();
  if (selectedPlayer && !eventData.includes(selectedPlayer)) return false;

  const timestamp = Date.parse(event.timestamp);
  if (startFilter.value) {
    const start = Date.parse(startFilter.value);
    if (!Number.isFinite(timestamp) || !Number.isFinite(start) || timestamp < start) return false;
  }
  if (endFilter.value) {
    const end = Date.parse(endFilter.value);
    if (!Number.isFinite(timestamp) || !Number.isFinite(end) || timestamp >= end + 60_000) return false;
  }
  return true;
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

  updateEventTypeOptions();
  updateEventFilterOptions();
  const filteredEvents = events.filter(matchesFilters);
  if (selectedEventId !== null && !filteredEvents.some(entry => eventId(entry) === selectedEventId)) {
    selectedEventId = null;
    detailMeta.textContent = "Select a message to inspect its data.";
    detailData.textContent = "";
    detailData.hidden = true;
  }
  if (filteredEvents.length === 0) {
    trafficList.replaceChildren(node("p", "empty-state", "No relay messages match these filters."));
    trafficStatus.textContent = `Showing 0 of ${events.length} recent relay messages.`;
    return;
  }

  const groups = groupConsecutiveEvents(filteredEvents);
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
  if (filteredEvents.length !== events.length) {
    trafficStatus.textContent = `Showing ${filteredEvents.length} of ${events.length} recent relay messages in ${groups.length} entries.`;
  } else if (groups.length !== filteredEvents.length) {
    trafficStatus.textContent = `Showing ${events.length} recent relay messages in ${groups.length} entries; consecutive duplicates are grouped.`;
  } else {
    trafficStatus.textContent = `Showing ${events.length} recent relay message${events.length === 1 ? "" : "s"}.`;
  }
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

export function clearRelayTraffic() {
  events = [];
  selectedEventId = null;
  detailMeta.textContent = "Select a message to inspect its data.";
  detailData.textContent = "";
  detailData.hidden = true;
  renderEvents();
}

filterForm.addEventListener("input", renderEvents);
filterForm.addEventListener("change", renderEvents);
filterForm.addEventListener("reset", () => setTimeout(renderEvents, 0));