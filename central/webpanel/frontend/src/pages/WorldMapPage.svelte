<script lang="ts">
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<section id="view-world-map" class="view" class:active aria-label="World Map" hidden={!active}>
  <form id="world-map-filter" class="statistics-filter page-filter-panel">
    <div class="filter-field"><label for="world-map-range">Date range</label><select id="world-map-range" name="range" data-clear-value="7d">
      <option value="24h">Last 24 hours</option><option value="7d" selected>Last 7 days</option>
      <option value="30d">Last 30 days</option><option value="90d">Last 90 days</option><option value="custom">Custom dates</option>
    </select></div>
    <div id="world-map-start-date-field" class="filter-field" hidden>
      <label for="world-map-start-date">Start date (UTC)</label>
      <input id="world-map-start-date" name="startDate" type="date">
    </div>
    <div id="world-map-end-date-field" class="filter-field" hidden>
      <label for="world-map-end-date">End date (UTC)</label>
      <input id="world-map-end-date" name="endDate" type="date">
    </div>
    <div class="filter-field"><label for="world-map-server">Server</label><select id="world-map-server" name="serverId"><option value="">All servers</option></select></div>
    <button type="button" class="quiet-button" data-clear-filters>Clear filters</button>
    <div class="filter-info">
      <button type="button" class="filter-info-button" aria-label="World Map privacy information" aria-describedby="world-map-privacy-tooltip">
        <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M12 16v-4m0-4h.01M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0Z" /></svg>
      </button>
      <span id="world-map-privacy-tooltip" class="filter-info-tooltip" role="tooltip">Approximate city-level IP geolocation is provided by ipwho.is. Only public IPs are looked up; map coordinates are rounded and raw addresses are never shown. The map loads four world tiles from OpenStreetMap when opened; this reveals your browser IP and map-tile requests to that service, but not player coordinates.</span>
    </div>
  </form>
  <p id="world-map-status" class="muted" role="status" aria-live="polite">Select World Map to load session locations.</p>
  <div class="world-map-layout">
    <section class="card world-map-card" aria-label="World map of player session concentrations">
      <svg id="world-map-svg" class="world-map-svg" viewBox="0 0 512 512" role="img" aria-labelledby="world-map-svg-title world-map-svg-description"></svg>
      <p class="world-map-attribution"><a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer">© OpenStreetMap contributors</a></p>
    </section>
    <Panel title="Session locations" titleId="world-map-locations-title">
      {#snippet headingDetails()}
        <p class="muted">Locations are grouped by rounded coordinates.</p>
      {/snippet}
      <ul id="world-map-locations" class="world-map-location-list">
        <li class="empty-state">Locations will appear here after geolocation completes.</li>
      </ul>
    </Panel>
  </div>
</section>