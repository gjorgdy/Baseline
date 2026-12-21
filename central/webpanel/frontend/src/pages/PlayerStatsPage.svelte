<script lang="ts">
  import DateRangeFields from "../components/DateRangeFields.svelte";
  import DataTable from "../components/DataTable.svelte";
  import FilterField from "../components/FilterField.svelte";
  import InfoTooltip from "../components/InfoTooltip.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<Page viewId="view-statistics" title="Player Stats" {active}>
  <form id="statistics-filter" class="statistics-filter page-filter-panel">
    <DateRangeFields idPrefix="statistics" />
    <FilterField label="Server" fieldId="statistics-server"><select id="statistics-server" name="serverId"><option value="">All servers</option></select></FilterField>
    <FilterField label="Player" fieldId="statistics-user"><select id="statistics-user" name="userId"><option value="">All players</option></select></FilterField>
    <button type="button" class="quiet-button" data-clear-filters>Clear filters</button>
    <button id="refresh-statistics" class="quiet-button" type="button">Refresh</button>
    <InfoTooltip label="Player Stats privacy information" tooltipId="statistics-privacy-tooltip">
      Sessions are keyed by Baseline account; only Minecraft-linked accounts appear in the player filter. First-seen counts use the retained 180-day history. Selecting one player hides general unique-player and chat/relay aggregates. Active-session time is clipped to the selected date range.
    </InfoTooltip>
  </form>
  <p id="statistics-status" class="muted" role="status" aria-live="polite">Loading player statistics…</p>
  <div id="statistics-summary" class="stats-grid" aria-live="polite"></div>
  <Panel title="Joins and active players" titleId="statistics-activity-title" panelClass="statistics-chart-card">
    {#snippet headingDetails()}
      <p class="muted">Hourly for periods up to 24 hours; daily for longer periods, UTC.</p>
    {/snippet}
    <div id="statistics-activity" class="activity-chart" aria-label="Player joins and activity by time bucket"></div>
  </Panel>
  <div class="management-grid statistics-tables">
    <Panel title="Server engagement" titleId="statistics-server-title">
      {#snippet headingDetails()}
        <p class="muted">Unique players, sessions, and play time.</p>
      {/snippet}
      <DataTable>
        {#snippet header()}
          <tr><th>Server</th><th data-general-statistics>Unique</th><th>Sessions</th><th>Play time</th></tr>
        {/snippet}
        <tbody id="statistics-server-engagement"><tr><td colspan="4" class="muted">Loading statistics…</td></tr></tbody>
      </DataTable>
    </Panel>
    <Panel title="Live players" titleId="statistics-live-title" panelId="statistics-live-card">
      {#snippet headingDetails()}
        <p class="muted">Player and connected-server counts are separate.</p>
      {/snippet}
      <DataTable>
        {#snippet header()}
          <tr><th>Server</th><th>Players</th><th>Connection</th></tr>
        {/snippet}
        <tbody id="statistics-live-servers"><tr><td colspan="3" class="muted">Loading live counts…</td></tr></tbody>
      </DataTable>
    </Panel>
    <Panel title="Active Player State" titleId="statistics-active-player-title" panelId="statistics-active-player-card" hidden>
      {#snippet headingDetails()}
        <p class="muted">Current session state for the selected player.</p>
      {/snippet}
      <p id="statistics-active-player-state" class="empty-state" role="status" aria-live="polite"></p>
    </Panel>
    <Panel title="Chat and relay volume" titleId="statistics-volume-title" panelId="statistics-chat-volume-card">
      {#snippet headingDetails()}
        <p class="muted">Counts only; message bodies and private messages are not retained.</p>
      {/snippet}
      <DataTable>
        {#snippet header()}
          <tr><th>Server</th><th>Platform</th><th>Messages</th><th>Fan-out failures</th></tr>
        {/snippet}
        <tbody id="statistics-chat-volume"><tr><td colspan="4" class="muted">Loading volume…</td></tr></tbody>
      </DataTable>
    </Panel>
  </div>
</Page>