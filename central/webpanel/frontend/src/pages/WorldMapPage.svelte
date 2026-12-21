<script lang="ts">
  import DateRangeFields from "../components/DateRangeFields.svelte";
  import FilterField from "../components/FilterField.svelte";
  import InfoTooltip from "../components/InfoTooltip.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<Page viewId="view-world-map" title="World Map" {active}>
  <form id="world-map-filter" class="statistics-filter page-filter-panel">
    <DateRangeFields idPrefix="world-map" />
    <FilterField label="Server" fieldId="world-map-server"><select id="world-map-server" name="serverId"><option value="">All servers</option></select></FilterField>
    <button type="button" class="quiet-button" data-clear-filters>Clear filters</button>
    <InfoTooltip label="World Map privacy information" tooltipId="world-map-privacy-tooltip">
      Approximate city-level IP geolocation is provided by ipwho.is. Only public IPs are looked up; map coordinates are rounded and raw addresses are never shown. The map loads four world tiles from OpenStreetMap when opened; this reveals your browser IP and map-tile requests to that service, but not player coordinates.
    </InfoTooltip>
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
</Page>