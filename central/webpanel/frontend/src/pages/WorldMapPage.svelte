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

  const locations = $derived(geography?.locations || []);

  $effect(() => {
    if (!active) return;
    showMapTiles = true;
    document.dispatchEvent(new CustomEvent("baseline-admin-world-map-filter-change", {
      detail: { range, startDate, endDate, serverId }
    }));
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
    return ((longitude + 180) / 360) * 512;
  }

  function latitudeY(latitude: number) {
    const clampedLatitude = Math.max(-85.05112878, Math.min(85.05112878, latitude));
    const latitudeRadians = clampedLatitude * Math.PI / 180;
    return (1 - Math.log(Math.tan(latitudeRadians) + 1 / Math.cos(latitudeRadians)) / Math.PI) / 2 * 512;
  }

  function markerRadius(sessionCount: number) {
    return 4 + Math.min(8, Math.log2(Math.max(1, sessionCount)));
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
      Approximate city-level IP geolocation is provided by ipwho.is. Only public IPs are looked up; map coordinates are rounded and raw addresses are never shown. The map loads four world tiles from OpenStreetMap when opened; this reveals your browser IP and map-tile requests to that service, but not player coordinates.
    </InfoTooltip>
  </form>
  <p id="world-map-status" class="muted" role="status" aria-live="polite">{status}</p>
  <div class="world-map-layout">
    <section class="card world-map-card" aria-label="World map of player session concentrations">
      <svg id="world-map-svg" class="world-map-svg" viewBox="0 0 512 512" role="img" aria-labelledby="world-map-svg-title world-map-svg-description">
        <title id="world-map-svg-title">Approximate player session locations</title>
        <desc id="world-map-svg-description">OpenStreetMap world tiles with rounded location markers sized by session count.</desc>
        {#if showMapTiles}
          <g class="world-map-tiles" aria-hidden="true">
            {#each [0, 1] as tileY (tileY)}
              {#each [0, 1] as tileX (tileX)}<image x={tileX * 256} y={tileY * 256} width="256" height="256" href={`https://tile.openstreetmap.org/1/${tileX}/${tileY}.png`} />{/each}
            {/each}
          </g>
        {/if}
        <g id="world-map-markers">
          {#each locations as location, index (`${location.latitude}-${location.longitude}-${index}`)}
            {@const name = locationName(location)}
            {@const description = `${name}: ${location.sessionCount} sessions, ${location.playerCount} players`}
            <circle class="world-map-marker" cx={longitudeX(location.longitude)} cy={latitudeY(location.latitude)}
                    r={markerRadius(location.sessionCount)} role="img" aria-label={description}><title>{description}</title></circle>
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