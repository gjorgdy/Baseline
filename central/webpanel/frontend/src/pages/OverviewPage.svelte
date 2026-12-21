<script lang="ts">
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<Page viewId="view-overview" title="Overview" {active}>
  <section id="stats" class="stats-grid" aria-label="Live activity statistics"></section>
  <p class="muted overview-live-note">Traffic totals include activity observed since this central server started.</p>
  <div class="overview-grid">
    <Panel title="Online Players" titleId="overview-players-title">
      {#snippet actions()}
        <button class="quiet-button" type="button" data-open-view="statistics">Go to Player Stats page</button>
      {/snippet}
      <div id="overview-players" class="item-list overview-list-scroll overview-player-list" aria-live="polite"></div>
    </Panel>
    <Panel title="Recent Player Joins &amp; Leaves" titleId="overview-player-activity-title">
      {#snippet actions()}
        <button class="quiet-button" type="button" data-open-view="statistics">Go to Player Stats page</button>
      {/snippet}
      <div id="overview-player-activity" class="overview-player-activity" aria-live="polite"></div>
    </Panel>
    <Panel title="Activity Trend" titleId="overview-activity-trend-title" panelClass="overview-trend-panel">
      {#snippet actions()}
        <button class="quiet-button" type="button" data-open-view="statistics">Go to Player Stats page</button>
      {/snippet}
      <div id="overview-activity-trend" class="overview-activity-trend" aria-live="polite"></div>
    </Panel>
    <Panel title="Server Capacity &amp; Health" titleId="overview-servers-title">
      {#snippet actions()}
        <button class="quiet-button" type="button" data-open-view="servers">Go to Servers page</button>
      {/snippet}
      <div id="overview-servers" class="item-list overview-list-scroll overview-server-list" aria-live="polite"></div>
    </Panel>
    <Panel title="Discord Bot" titleId="overview-discord-title" panelId="overview-discord-panel" hidden>
      {#snippet actions()}
        <button class="quiet-button" type="button" data-open-view="status">Go to Status page</button>
      {/snippet}
      <div id="overview-discord-status" class="item-list"></div>
    </Panel>
    <Panel title="Recent Audit Log" titleId="overview-audit-title" panelId="overview-audit-panel" viewerHide>
      {#snippet actions()}
        <button class="quiet-button" type="button" data-open-view="audit">Go to Audit Log page</button>
      {/snippet}
      <div id="overview-audit" class="overview-audit-list" aria-live="polite"><p class="muted">Waiting for audit entries…</p></div>
    </Panel>
  </div>
</Page>