<script lang="ts">
  import DataTable from "../components/DataTable.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";
  import ResourceTableActions from "../components/ResourceTableActions.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<Page viewId="view-servers" title="Servers" {active}>
  <div class="server-inventory-layout">
    <Panel title="Servers" titleId="servers-title">
      {#snippet actions()}
        <ResourceTableActions searchTarget="#servers" searchPlaceholder="Search servers" searchLabel="Search servers" createResource="server" createLabel="Create server" />
      {/snippet}
      <DataTable>
        {#snippet header()}
          <tr><th>Server ID</th><th>Display Name</th><th>Platform</th><th>Profile picture URL</th><th>Connection</th><th data-actions-column>Actions</th></tr>
        {/snippet}
        <tbody id="servers"><tr><td colspan="6" class="muted">Loading servers…</td></tr></tbody>
      </DataTable>
    </Panel>
    <Panel element="aside" title="Selected server" titleId="server-details-title" panelClass="server-details-panel" hidden>
      {#snippet headingDetails()}
        <p id="server-details-subtitle" class="muted">Select a server to view its live details.</p>
      {/snippet}
      {#snippet actions()}
        <button class="quiet-button icon-button" type="button" data-close-server-details aria-label="Close server details" title="Close server details" hidden><svg aria-hidden="true" viewBox="0 0 24 24"><path d="M6 6l12 12M18 6L6 18" /></svg></button>
      {/snippet}
      <p id="server-details-empty" class="empty-state">No server selected.</p>
      <div id="server-details-content" hidden>
        <div class="server-detail-metrics">
          <div><span>Users online</span><strong id="server-online-count">—</strong></div>
          <div><span>Uptime</span><strong id="server-uptime">—</strong></div>
        </div>
        <section class="server-detail-group" aria-labelledby="online-players-title">
          <h3 id="online-players-title">Online users</h3>
          <div id="server-online-players" class="server-player-list"></div>
        </section>
        <section class="server-detail-group" aria-labelledby="whitelisted-players-title">
          <h3 id="whitelisted-players-title">Whitelisted players <span id="server-whitelist-count" class="muted"></span></h3>
          <div id="server-whitelisted-players" class="server-player-list"></div>
        </section>
      </div>
    </Panel>
  </div>
</Page>