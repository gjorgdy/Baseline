import { initializeDateRangeFilter } from "./date-range-filter.js";

const SVG_NAMESPACE = "http://www.w3.org/2000/svg";
const MAP_TILE_ORIGIN = "https://tile.openstreetmap.org/1";
const MAP_TILE_SIZE = 256;
const MAP_SIZE = MAP_TILE_SIZE * 2;

function svgElement(name, attributes = {}) {
  const element = document.createElementNS(SVG_NAMESPACE, name);
  Object.entries(attributes).forEach(([name, value]) => element.setAttribute(name, value));
  return element;
}

function longitudeX(longitude) {
  return ((longitude + 180) / 360) * MAP_SIZE;
}

function latitudeY(latitude) {
  const clampedLatitude = Math.max(-85.05112878, Math.min(85.05112878, latitude));
  const latitudeRadians = clampedLatitude * Math.PI / 180;
  return (1 - Math.log(Math.tan(latitudeRadians) + 1 / Math.cos(latitudeRadians)) / Math.PI)
    / 2 * MAP_SIZE;
}

function buildMapBackground(svg) {
  const title = svgElement("title", { id: "world-map-svg-title" });
  title.textContent = "Approximate player session locations";
  const description = svgElement("desc", { id: "world-map-svg-description" });
  description.textContent = "OpenStreetMap world tiles with rounded location markers sized by session count.";
  const tiles = svgElement("g", { class: "world-map-tiles", "aria-hidden": "true" });
  for (let tileY = 0; tileY < 2; tileY++) {
    for (let tileX = 0; tileX < 2; tileX++) {
      tiles.append(svgElement("image", {
        x: tileX * MAP_TILE_SIZE,
        y: tileY * MAP_TILE_SIZE,
        width: MAP_TILE_SIZE,
        height: MAP_TILE_SIZE,
        href: `${MAP_TILE_ORIGIN}/${tileX}/${tileY}.png`
      }));
    }
  }
  const markers = svgElement("g", { id: "world-map-markers" });
  svg.replaceChildren(title, description, tiles, markers);
}

function renderLocationList(list, locations) {
  if (!locations.length) {
    const empty = document.createElement("li");
    empty.className = "empty-state";
    empty.textContent = "No geolocated player sessions are available for this period yet.";
    list.replaceChildren(empty);
    return;
  }
  list.replaceChildren(...locations.map(location => {
    const item = document.createElement("li");
    item.className = "world-map-location";
    const place = document.createElement("strong");
    place.textContent = [location.city, location.region, location.country].filter(Boolean).join(", ");
    const counts = document.createElement("span");
    counts.textContent = `${location.sessionCount} ${location.sessionCount === 1 ? "session" : "sessions"} · ${location.playerCount} ${location.playerCount === 1 ? "player" : "players"}`;
    item.append(place, counts);
    return item;
  }));
}

function renderWorldMap(data) {
  const locations = Array.isArray(data.locations) ? data.locations : [];
  const markers = document.querySelector("#world-map-markers");
  const list = document.querySelector("#world-map-locations");
  const status = document.querySelector("#world-map-status");
  markers.replaceChildren(...locations.map(location => {
    const radius = 4 + Math.min(8, Math.log2(Math.max(1, location.sessionCount)));
    const marker = svgElement("circle", {
      class: "world-map-marker",
      cx: longitudeX(location.longitude),
      cy: latitudeY(location.latitude),
      r: radius,
      tabindex: 0,
      role: "img"
    });
    const place = [location.city, location.region, location.country].filter(Boolean).join(", ");
    const description = `${place}: ${location.sessionCount} sessions, ${location.playerCount} players`;
    marker.setAttribute("aria-label", description);
    const title = svgElement("title");
    title.textContent = description;
    marker.append(title);
    return marker;
  }));
  renderLocationList(list, locations);
  const sessionCount = locations.reduce((total, location) => total + location.sessionCount, 0);
  status.textContent = locations.length
    ? `${sessionCount} ${sessionCount === 1 ? "session" : "sessions"} across ${locations.length} locations.`
    : "No geolocated player sessions are available for this period yet.";
}

export function updateWorldMapServerOptions(servers) {
  const select = document.querySelector("#world-map-server");
  if (!select) return;
  const selectedServer = select.value;
  const options = [new Option("All servers", ""), ...servers.map(server => new Option(server.name, server.id))];
  select.replaceChildren(...options);
  select.value = servers.some(server => server.id === selectedServer) ? selectedServer : "";
}

export function initializeWorldMap() {
  const view = document.querySelector("#view-world-map");
  if (!view) return;
  const svg = document.querySelector("#world-map-svg");
  const form = document.querySelector("#world-map-filter");
  const range = document.querySelector("#world-map-range");
  const startDate = document.querySelector("#world-map-start-date");
  const endDate = document.querySelector("#world-map-end-date");
  const dateRangeFilter = initializeDateRangeFilter({
    range,
    startDate,
    endDate,
    startDateField: document.querySelector("#world-map-start-date-field"),
    endDateField: document.querySelector("#world-map-end-date-field")
  });
  const server = document.querySelector("#world-map-server");
  const status = document.querySelector("#world-map-status");
  const clearFiltersButton = form.querySelector("[data-clear-filters]");

  let requestNumber = 0;
  let backgroundLoaded = false;
  const loadLocations = async () => {
    const currentRequest = ++requestNumber;
    status.textContent = "Loading session locations…";
    if (!backgroundLoaded) {
      buildMapBackground(svg);
      backgroundLoaded = true;
    }
    const parameters = new URLSearchParams({ range: range.value });
    const dateRangeError = dateRangeFilter.appendTo(parameters);
    if (dateRangeError) {
      status.textContent = dateRangeError;
      return;
    }
    if (server.value) parameters.set("serverId", server.value);
    try {
      const response = await fetch(`/api/geography?${parameters}`, { headers: { Accept: "application/json" } });
      const data = await response.json();
      if (!response.ok) throw new Error(data.error || "Could not load session locations");
      if (currentRequest === requestNumber) renderWorldMap(data);
    } catch (error) {
      if (currentRequest === requestNumber) status.textContent = error.message;
    }
  };

  form.addEventListener("submit", event => {
    event.preventDefault();
    loadLocations();
  });
  range.addEventListener("change", loadLocations);
  startDate.addEventListener("change", () => {
    if (range.value === "custom") loadLocations();
  });
  endDate.addEventListener("change", () => {
    if (range.value === "custom") loadLocations();
  });
  server.addEventListener("change", loadLocations);
  clearFiltersButton.addEventListener("click", () => {
    dateRangeFilter.reset();
    server.value = "";
    loadLocations();
  });
  document.querySelector('[data-view-target="world-map"]').addEventListener("click", loadLocations);
}