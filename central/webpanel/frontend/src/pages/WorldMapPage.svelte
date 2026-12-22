<script lang="ts">
  import DateRangeFields from "../components/DateRangeFields.svelte";
  import FilterField from "../components/FilterField.svelte";
  import InfoTooltip from "../components/InfoTooltip.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";

  let { active, servers, geography, status } = $props<{
    active: boolean;
    servers: any[];
    geography: any;
    status: string;
  }>();
  let range = $state("7d");
  let startDate = $state("");
  let endDate = $state("");
  let serverId = $state("");
  let showMapTiles = $state(false);

  const MAP_SIZE = 512;
  const MAP_TILE_ORIGIN = "https://tile.openstreetmap.org";
  const MAX_MAP_TILE_ZOOM = 18;
  const MIN_MAP_VIEW_SIZE = MAP_SIZE / 2 ** (MAX_MAP_TILE_ZOOM - 1);
  const MAX_MAP_VIEW_SIZE = MAP_SIZE * 2;
  const MAP_FIT_PADDING = 24;
  const MARKER_VIEWPORT_RATIO = 20;
  let mapView = $state({ x: 0, y: 0, size: MAP_SIZE });
  let dragging = $state(false);
  let dragState = null;
  const mapViewBox = $derived(`${mapView.x} ${mapView.y} ${mapView.size} ${mapView.size}`);
  const mapTileZoom = $derived(Math.max(1, Math.min(MAX_MAP_TILE_ZOOM,
    Math.round(Math.log2(MAP_SIZE / mapView.size)) + 1)));
  const mapTiles = $derived(buildMapTiles(mapView, mapTileZoom));

  const locations = $derived(geography?.locations || []);

  $effect(() => {
    if (!active) return;
    showMapTiles = true;
    document.dispatchEvent(new CustomEvent("baseline-admin-world-map-filter-change", {
      detail: { range, startDate, endDate, serverId }
    }));
  });

  $effect(() => {
    if (!active) return;
    if (!geography) {
      resetMapView();
      return;
    }
    fitMapToLocations(locations);
  });

  function updateDateRange(filters: { range: string; startDate: string; endDate: string }) {
    range = filters.range;
    startDate = filters.startDate;
    endDate = filters.endDate;
  }

  function clearFilters() {
    range = "7d";
    startDate = "";
    endDate = "";
    serverId = "";
  }

  function longitudeX(longitude: number) {
    return ((longitude + 180) / 360) * MAP_SIZE;
  }

  function latitudeY(latitude: number) {
    const clampedLatitude = Math.max(-85.05112878, Math.min(85.05112878, latitude));
    const latitudeRadians = clampedLatitude * Math.PI / 180;
    return (1 - Math.log(Math.tan(latitudeRadians) + 1 / Math.cos(latitudeRadians)) / Math.PI) / 2 * MAP_SIZE;
  }

  function baseMarkerRadius(sessionCount: number) {
    return 4 + Math.min(8, Math.log2(Math.max(1, sessionCount)));
  }

  function markerRadius(sessionCount: number) {
    return Math.min(baseMarkerRadius(sessionCount), mapView.size / MARKER_VIEWPORT_RATIO);
  }

  function buildMapTiles(view, zoom) {
    const tileSize = MAP_SIZE / 2 ** zoom;
    const tileCount = 2 ** zoom;
    const firstX = Math.max(0, Math.floor((view.x - tileSize) / tileSize));
    const firstY = Math.max(0, Math.floor((view.y - tileSize) / tileSize));
    const lastX = Math.min(tileCount - 1, Math.floor((view.x + view.size + tileSize) / tileSize));
    const lastY = Math.min(tileCount - 1, Math.floor((view.y + view.size + tileSize) / tileSize));
    const tiles = [];
    for (let tileY = firstY; tileY <= lastY; tileY++) {
      for (let tileX = firstX; tileX <= lastX; tileX++) {
        tiles.push({
          key: `${zoom}/${tileX}/${tileY}`,
          x: tileX * tileSize,
          y: tileY * tileSize,
          size: tileSize,
          href: `${MAP_TILE_ORIGIN}/${zoom}/${tileX}/${tileY}.png`
        });
      }
    }
    return tiles;
  }

  function setMapView(centerX: number, centerY: number, size: number) {
    const constrainedSize = Math.max(MIN_MAP_VIEW_SIZE, Math.min(MAX_MAP_VIEW_SIZE, size));
    mapView = {
      x: centerX - constrainedSize / 2,
      y: centerY - constrainedSize / 2,
      size: constrainedSize
    };
  }

  function resetMapView() {
    mapView = { x: 0, y: 0, size: MAP_SIZE };
  }

  function fitMapToLocations(items = locations) {
    const points = items.map(location => ({
      x: longitudeX(location.longitude),
      y: latitudeY(location.latitude),
      radius: baseMarkerRadius(location.sessionCount)
    })).filter(point => Number.isFinite(point.x) && Number.isFinite(point.y) && Number.isFinite(point.radius));
    if (!points.length) {
      resetMapView();
      return;
    }
    let minX = Infinity;
    let minY = Infinity;
    let maxX = -Infinity;
    let maxY = -Infinity;
    points.forEach(point => {
      minX = Math.min(minX, point.x - point.radius);
      minY = Math.min(minY, point.y - point.radius);
      maxX = Math.max(maxX, point.x + point.radius);
      maxY = Math.max(maxY, point.y + point.radius);
    });
    const size = Math.max(
      MIN_MAP_VIEW_SIZE,
      maxX - minX + MAP_FIT_PADDING * 2,
      maxY - minY + MAP_FIT_PADDING * 2
    );
    setMapView((minX + maxX) / 2, (minY + maxY) / 2, size);
  }

  function zoomMap(factor: number) {
    if (dragging) return;
    setMapView(
      mapView.x + mapView.size / 2,
      mapView.y + mapView.size / 2,
      mapView.size * factor
    );
  }

  function handleMapWheel(event) {
    if (dragging) return;
    event.preventDefault();
    const delta = Number.isFinite(event.deltaY) ? Math.max(-100, Math.min(100, event.deltaY)) : 0;
    zoomMap(Math.exp(delta * 0.002));
  }

  function startMapDrag(event) {
    if (event.button !== 0 || !active) return;
    const svg = event.currentTarget;
    dragState = {
      pointerId: event.pointerId,
      clientX: event.clientX,
      clientY: event.clientY,
      viewX: mapView.x,
      viewY: mapView.y,
      size: mapView.size
    };
    dragging = true;
    if (typeof svg.setPointerCapture === "function") svg.setPointerCapture(event.pointerId);
    event.preventDefault();
  }

  function constrainMapView(view) {
    if (view.size >= MAP_SIZE) {
      return { ...view, x: (MAP_SIZE - view.size) / 2, y: (MAP_SIZE - view.size) / 2 };
    }
    return {
      ...view,
      x: Math.max(0, Math.min(MAP_SIZE - view.size, view.x)),
      y: Math.max(0, Math.min(MAP_SIZE - view.size, view.y))
    };
  }

  function moveMap(event) {
    if (!dragState || event.pointerId !== dragState.pointerId) return;
    const bounds = event.currentTarget.getBoundingClientRect();
    const viewportSize = Math.min(bounds.width, bounds.height) || bounds.width;
    if (!viewportSize) return;
    const scale = dragState.size / viewportSize;
    mapView = constrainMapView({
      ...mapView,
      x: dragState.viewX - (event.clientX - dragState.clientX) * scale,
      y: dragState.viewY - (event.clientY - dragState.clientY) * scale
    });
    event.preventDefault();
  }

  function endMapDrag(event) {
    if (!dragState || event.pointerId !== dragState.pointerId) return;
    const svg = event.currentTarget;
    dragState = null;
    dragging = false;
    if (typeof svg.hasPointerCapture === "function" && svg.hasPointerCapture(event.pointerId)) {
      svg.releasePointerCapture(event.pointerId);
    }
  }

  function locationName(location: any) {
    return [location.city, location.region, location.country].filter(Boolean).join(", ");
  }
</script>

<Page viewId="view-world-map" title="World Map" {active}>
  <form id="world-map-filter" class="statistics-filter page-filter-panel" onsubmit={(event) => event.preventDefault()}>
    <DateRangeFields idPrefix="world-map" {range} {startDate} {endDate} onChange={updateDateRange} />
    <FilterField label="Server" fieldId="world-map-server"><select id="world-map-server" name="serverId" value={serverId} onchange={(event) => serverId = event.currentTarget.value}>
      <option value="">All servers</option>{#each servers as server (server.id)}<option value={server.id}>{server.name}</option>{/each}
    </select></FilterField>
    <button type="button" class="quiet-button" data-clear-filters onclick={clearFilters}>Clear filters</button>
    <InfoTooltip label="World Map privacy information" tooltipId="world-map-privacy-tooltip">
      Approximate city-level IP geolocation is provided by ipwho.is. Only public IPs are looked up; map coordinates are rounded and raw addresses are never shown. The map loads OpenStreetMap tiles for the visible area and adjacent tiles at the current zoom level when opened, moved, or zoomed. This reveals your browser IP and viewed map area to that service; raw addresses and player identifiers are not sent.
    </InfoTooltip>
  </form>
  <p id="world-map-status" class="muted" role="status" aria-live="polite">{status}</p>
  <div class="world-map-layout">
    <section class="card world-map-card" aria-label="World map of player session concentrations">
      <div class="world-map-controls" role="group" aria-label="Map zoom controls">
        <button id="world-map-zoom-out" type="button" class="quiet-button" aria-label="Zoom out" title="Zoom out" onclick={() => zoomMap(1.5)}>-</button>
        <span class="world-map-zoom-level" aria-live="polite">z{mapTileZoom}</span>
        <button id="world-map-zoom-in" type="button" class="quiet-button" aria-label="Zoom in" title="Zoom in" onclick={() => zoomMap(2 / 3)}>+</button>
        <button id="world-map-fit" type="button" class="quiet-button" aria-label="Fit all points" title="Fit all points" onclick={() => fitMapToLocations()}>Fit points</button>
      </div>
      <svg id="world-map-svg" class="world-map-svg" class:dragging={dragging} viewBox={mapViewBox} data-tile-zoom={mapTileZoom}
           role="img" aria-labelledby="world-map-svg-title world-map-svg-description"
           onpointerdown={startMapDrag} onpointermove={moveMap} onpointerup={endMapDrag} onpointercancel={endMapDrag} onwheel={handleMapWheel}>
        <title id="world-map-svg-title">Approximate player session locations</title>
        <desc id="world-map-svg-description">OpenStreetMap tiles at the current zoom level with rounded location markers sized by session count. Drag to pan and scroll or use the controls to zoom.</desc>
        {#if showMapTiles}
          <g class="world-map-tiles" aria-hidden="true">
            {#each mapTiles as tile (tile.key)}<image x={tile.x} y={tile.y} width={tile.size} height={tile.size} href={tile.href} />{/each}
          </g>
        {/if}
        <g id="world-map-markers">
          {#each locations as location, index (`${location.latitude}-${location.longitude}-${index}`)}
            {@const name = locationName(location)}
            {@const description = `${name}: ${location.sessionCount} sessions, ${location.playerCount} players`}
            <circle class="world-map-marker" cx={longitudeX(location.longitude)} cy={latitudeY(location.latitude)}
                    r={markerRadius(location.sessionCount)} vector-effect="non-scaling-stroke" role="img" aria-label={description}><title>{description}</title></circle>
          {/each}
        </g>
      </svg>
      <p class="world-map-attribution"><a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer">© OpenStreetMap contributors</a></p>
    </section>
    <Panel title="Session locations" titleId="world-map-locations-title">
      {#snippet headingDetails()}
        <p class="muted">Locations are grouped by rounded coordinates.</p>
      {/snippet}
      <ul id="world-map-locations" class="world-map-location-list" aria-live="polite">
        {#if locations.length}
          {#each locations as location, index (`${location.latitude}-${location.longitude}-${index}`)}
            <li class="world-map-location"><strong>{locationName(location)}</strong><span>{location.sessionCount} {location.sessionCount === 1 ? "session" : "sessions"} · {location.playerCount} {location.playerCount === 1 ? "player" : "players"}</span></li>
          {/each}
        {:else if geography}
          <li class="empty-state">No geolocated player sessions are available for this period yet.</li>
        {:else}
          <li class="empty-state">Locations will appear here after geolocation completes.</li>
        {/if}
      </ul>
    </Panel>
  </div>
</Page>