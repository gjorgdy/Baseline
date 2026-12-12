const SVG_NAMESPACE = "http://www.w3.org/2000/svg";
const LAND_PATHS = [
  "M 39 111 L 59 91 L 86 82 L 108 70 L 131 75 L 149 88 L 173 94 L 193 111 L 214 121 L 231 138 L 252 153 L 247 168 L 230 178 L 219 194 L 201 201 L 189 219 L 176 231 L 165 220 L 154 204 L 143 190 L 135 170 L 119 165 L 105 150 L 91 146 L 78 130 L 58 128 Z",
  "M 86 86 L 75 68 L 92 56 L 119 61 L 130 72 Z",
  "M 398 72 L 413 55 L 435 59 L 445 75 L 439 100 L 425 116 L 410 106 Z",
  "M 320 226 L 341 218 L 360 224 L 375 239 L 391 250 L 405 271 L 411 294 L 405 317 L 397 340 L 389 366 L 379 393 L 368 419 L 354 443 L 342 427 L 338 401 L 330 379 L 326 354 L 318 330 L 313 305 L 307 281 L 309 255 Z",
  "M 480 116 L 497 104 L 518 107 L 531 98 L 550 105 L 559 119 L 550 131 L 537 135 L 529 148 L 516 154 L 502 146 L 493 135 L 480 132 Z",
  "M 502 158 L 523 151 L 544 158 L 561 176 L 572 198 L 568 222 L 558 245 L 550 270 L 539 296 L 526 322 L 513 340 L 503 321 L 495 298 L 490 274 L 482 251 L 484 226 L 478 204 L 483 181 Z",
  "M 560 101 L 581 91 L 606 94 L 626 85 L 650 92 L 670 86 L 693 95 L 712 89 L 733 98 L 755 91 L 778 100 L 801 96 L 826 106 L 849 102 L 876 113 L 900 126 L 914 143 L 901 157 L 880 159 L 862 173 L 840 178 L 824 191 L 800 194 L 780 207 L 760 203 L 742 212 L 721 203 L 701 210 L 681 199 L 663 204 L 645 191 L 628 194 L 610 179 L 591 176 L 580 159 L 564 149 L 553 130 Z",
  "M 776 337 L 795 328 L 818 332 L 838 344 L 854 359 L 850 379 L 832 390 L 809 387 L 789 376 L 777 359 Z",
  "M 876 255 L 882 264 L 879 278 L 873 270 Z"
];

function svgElement(name, attributes = {}) {
  const element = document.createElementNS(SVG_NAMESPACE, name);
  Object.entries(attributes).forEach(([name, value]) => element.setAttribute(name, value));
  return element;
}

function longitudeX(longitude) {
  return ((longitude + 180) / 360) * 1000;
}

function latitudeY(latitude) {
  return ((90 - latitude) / 180) * 500;
}

function buildMapBackground(svg) {
  const title = svgElement("title", { id: "world-map-svg-title" });
  title.textContent = "Approximate player session locations";
  const description = svgElement("desc", { id: "world-map-svg-description" });
  description.textContent = "A world map with rounded location markers sized by session count.";
  const background = svgElement("rect", { class: "world-map-background", x: 0, y: 0, width: 1000, height: 500 });
  const grid = svgElement("g", { class: "world-map-grid", "aria-hidden": "true" });
  [-60, -30, 0, 30, 60].forEach(latitude => {
    const y = latitudeY(latitude);
    grid.append(svgElement("line", { x1: 0, y1: y, x2: 1000, y2: y }));
  });
  [-120, -60, 0, 60, 120].forEach(longitude => {
    const x = longitudeX(longitude);
    grid.append(svgElement("line", { x1: x, y1: 0, x2: x, y2: 500 }));
  });
  const land = svgElement("g", { class: "world-map-land", "aria-hidden": "true" });
  LAND_PATHS.forEach(path => land.append(svgElement("path", { d: path })));
  const markers = svgElement("g", { id: "world-map-markers" });
  svg.replaceChildren(title, description, background, grid, land, markers);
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
  const server = document.querySelector("#world-map-server");
  const status = document.querySelector("#world-map-status");
  buildMapBackground(svg);

  let requestNumber = 0;
  const loadLocations = async () => {
    const currentRequest = ++requestNumber;
    status.textContent = "Loading session locations…";
    const parameters = new URLSearchParams({ range: range.value });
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
  server.addEventListener("change", loadLocations);
  document.querySelector('[data-view-target="world-map"]').addEventListener("click", loadLocations);
}