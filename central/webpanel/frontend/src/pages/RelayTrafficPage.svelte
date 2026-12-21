<script lang="ts">
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<section id="view-traffic" class="view" class:active aria-label="Relay Traffic" hidden={!active}>
  <div class="relay-traffic-layout">
    <Panel title="Messages" titleId="relay-traffic-list-title">
      {#snippet headingDetails()}
        <p id="relay-traffic-status" class="muted" role="status" aria-live="polite">Waiting for relay messages…</p><p class="muted">Most recent messages appear first.</p>
      {/snippet}
      <form id="relay-traffic-filter" class="traffic-filter" aria-label="Filter relay traffic">
        <div class="filter-field"><label for="relay-traffic-type-filter">Event type</label><select id="relay-traffic-type-filter"><option value="">All event types</option></select></div>
        <div class="filter-field"><label for="relay-traffic-server-filter">Server</label><select id="relay-traffic-server-filter"><option value="">All servers</option></select></div>
        <div class="filter-field"><label for="relay-traffic-player-filter">Player</label><select id="relay-traffic-player-filter"><option value="">All players</option></select></div>
        <div class="filter-field"><label for="relay-traffic-start-filter">From</label><input id="relay-traffic-start-filter" type="datetime-local"></div>
        <div class="filter-field"><label for="relay-traffic-end-filter">To</label><input id="relay-traffic-end-filter" type="datetime-local"></div>
        <button class="quiet-button" type="reset">Clear filters</button>
      </form>
      <div class="traffic-list-header" aria-hidden="true"><span>Timestamp</span><span>Type</span><span>Direction</span><span>Source</span></div>
      <div id="relay-traffic-list" class="relay-traffic-list" role="list" aria-label="Recent relay messages">
        <p class="empty-state">Relay messages will appear here as they arrive.</p>
      </div>
    </Panel>
    <Panel element="aside" title="Message data" titleId="relay-traffic-details-title" panelClass="relay-traffic-details-panel">
      <p id="relay-traffic-detail-meta" class="muted" role="status">Select a message to inspect its data.</p>
      <pre id="relay-traffic-details" hidden></pre>
    </Panel>
  </div>
</section>