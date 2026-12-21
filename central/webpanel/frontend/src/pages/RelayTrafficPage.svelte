<script lang="ts">
  import FilterField from "../components/FilterField.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<Page viewId="view-traffic" title="Relay Traffic" {active}>
  <div class="relay-traffic-layout">
    <Panel title="Messages" titleId="relay-traffic-list-title">
      {#snippet headingDetails()}
        <p id="relay-traffic-status" class="muted" role="status" aria-live="polite">Waiting for relay messages…</p><p class="muted">Most recent messages appear first.</p>
      {/snippet}
      <form id="relay-traffic-filter" class="traffic-filter" aria-label="Filter relay traffic">
        <FilterField label="Event type" fieldId="relay-traffic-type-filter"><select id="relay-traffic-type-filter"><option value="">All event types</option></select></FilterField>
        <FilterField label="Server" fieldId="relay-traffic-server-filter"><select id="relay-traffic-server-filter"><option value="">All servers</option></select></FilterField>
        <FilterField label="Player" fieldId="relay-traffic-player-filter"><select id="relay-traffic-player-filter"><option value="">All players</option></select></FilterField>
        <FilterField label="From" fieldId="relay-traffic-start-filter"><input id="relay-traffic-start-filter" type="datetime-local"></FilterField>
        <FilterField label="To" fieldId="relay-traffic-end-filter"><input id="relay-traffic-end-filter" type="datetime-local"></FilterField>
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
</Page>