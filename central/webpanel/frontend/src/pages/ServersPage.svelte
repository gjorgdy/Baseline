<script lang="ts">
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<section id="view-servers" class="view" class:active aria-label="Servers" hidden={!active}>
  <div class="server-inventory-layout">
    <Panel title="Servers" titleId="servers-title">
      {#snippet actions()}
        <div class="heading-actions resource-heading-actions"><input type="search" data-table-search="#servers" placeholder="Search servers" aria-label="Search servers"><button class="quiet-button" type="button" data-create-resource="server">Create server</button></div>
      {/snippet}
      <div class="table-scroll"><table><thead><tr><th>Server ID</th><th>Display Name</th><th>Platform</th><th>Profile picture URL</th><th>Connection</th><th data-actions-column>Actions</th></tr></thead><tbody id="servers"><tr><td colspan="6" class="muted">Loading servers…</td></tr></tbody></table></div>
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
</section>