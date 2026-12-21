<script lang="ts">
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<section id="view-statistics" class="view" class:active aria-label="Player Stats" hidden={!active}>
  <form id="statistics-filter" class="statistics-filter page-filter-panel">
    <div class="filter-field"><label for="statistics-range">Date range</label><select id="statistics-range" name="range" data-clear-value="7d">
      <option value="24h">Last 24 hours</option><option value="7d" selected>Last 7 days</option>
      <option value="30d">Last 30 days</option><option value="90d">Last 90 days</option><option value="custom">Custom dates</option>
    </select></div>
    <div id="statistics-start-date-field" class="filter-field" hidden>
      <label for="statistics-start-date">Start date (UTC)</label>
      <input id="statistics-start-date" name="startDate" type="date">
    </div>
    <div id="statistics-end-date-field" class="filter-field" hidden>
      <label for="statistics-end-date">End date (UTC)</label>
      <input id="statistics-end-date" name="endDate" type="date">
    </div>
    <div class="filter-field"><label for="statistics-server">Server</label><select id="statistics-server" name="serverId"><option value="">All servers</option></select></div>
    <div class="filter-field"><label for="statistics-user">Player</label><select id="statistics-user" name="userId"><option value="">All players</option></select></div>
    <button type="button" class="quiet-button" data-clear-filters>Clear filters</button>
    <button id="refresh-statistics" class="quiet-button" type="button">Refresh</button>
    <div class="filter-info">
      <button type="button" class="filter-info-button" aria-label="Player Stats privacy information" aria-describedby="statistics-privacy-tooltip">
        <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M12 16v-4m0-4h.01M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0Z" /></svg>
      </button>
      <span id="statistics-privacy-tooltip" class="filter-info-tooltip" role="tooltip">Sessions are keyed by Baseline account; only Minecraft-linked accounts appear in the player filter. First-seen counts use the retained 180-day history. Selecting one player hides general unique-player and chat/relay aggregates. Active-session time is clipped to the selected date range.</span>
    </div>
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
      <div class="table-scroll"><table><thead><tr><th>Server</th><th data-general-statistics>Unique</th><th>Sessions</th><th>Play time</th></tr></thead>
        <tbody id="statistics-server-engagement"><tr><td colspan="4" class="muted">Loading statistics…</td></tr></tbody></table></div>
    </Panel>
    <Panel title="Live players" titleId="statistics-live-title" panelId="statistics-live-card">
      {#snippet headingDetails()}
        <p class="muted">Player and connected-server counts are separate.</p>
      {/snippet}
      <div class="table-scroll"><table><thead><tr><th>Server</th><th>Players</th><th>Connection</th></tr></thead>
        <tbody id="statistics-live-servers"><tr><td colspan="3" class="muted">Loading live counts…</td></tr></tbody></table></div>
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
      <div class="table-scroll"><table><thead><tr><th>Server</th><th>Platform</th><th>Messages</th><th>Fan-out failures</th></tr></thead>
        <tbody id="statistics-chat-volume"><tr><td colspan="4" class="muted">Loading volume…</td></tr></tbody></table></div>
    </Panel>
  </div>
</section>