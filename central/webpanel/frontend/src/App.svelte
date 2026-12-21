<script lang="ts">
  import { onMount } from "svelte";

  const authMode = document.documentElement.dataset.authMode || "loopback";
  const viewerMode = document.documentElement.dataset.viewerMode === "true";
  const serverName = document.querySelector('meta[name="baseline-server-name"]')?.content || "Central";
  const logoUrl = document.querySelector('meta[name="baseline-logo-url"]')?.content || "./assets/favicon.png";

  function openThemePicker() {
    const themeSelect = document.querySelector<HTMLSelectElement>("#theme-select");
    if (!themeSelect) return;
    if (typeof themeSelect.showPicker === "function") {
      themeSelect.showPicker();
      return;
    }
    themeSelect.focus();
    themeSelect.click();
  }

  onMount(() => {
    import("../../src/main/resources/eu/hexasis/baseline/admin/js/app.js").catch(() => {
      const connectionStatus = document.querySelector("#connection-status");
      if (!connectionStatus) return;
      connectionStatus.textContent = "Admin panel scripts could not be loaded";
      connectionStatus.dataset.state = "error";
    });
  });
</script>

<div class="topbar-stack">
  <header class="topbar-shell">
    <div class="topbar">
      <img class="brand-mark" src={logoUrl} alt="">
      <div class="brand-copy"><strong>{serverName}</strong><span>Central Server</span></div>
      <button id="navigation-toggle" class="quiet-button navigation-toggle" type="button"
              aria-expanded="false" aria-controls="admin-navigation" aria-label="Open navigation">
        <span aria-hidden="true">☰</span>
      </button>
    </div>
  </header>
  <div class="topbar-meta">
    <span id="connection-status" class="connection-status" role="status" aria-live="polite" data-state="connecting">Connecting to live updates</span>
    <div class="topbar-actions">
      <span id="access-role" class="access-role"
            aria-label={viewerMode ? "Viewer permission" : authMode === "oidc" ? "Administrator permission" : "Loopback permission"}
            title={viewerMode ? "Viewer permission" : authMode === "oidc" ? "Administrator permission" : "Loopback permission"}>
        {viewerMode ? "VWR" : authMode === "oidc" ? "ADM" : "LB"}
      </span>
      {#if authMode === "oidc"}
        <button id="logout-button" class="quiet-button icon-button" type="button" aria-label="Sign out" title="Sign out">
          <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M10 17l5-5-5-5M15 12H3M12 3h7a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-7" /></svg>
        </button>
      {:else}
        <button id="viewer-mode-toggle" class="quiet-button icon-button" type="button" aria-label="Toggle viewer mode" title="Toggle viewer mode" aria-pressed="false">
          <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12Z" /><circle cx="12" cy="12" r="3" /></svg>
        </button>
      {/if}
      <div id="theme-picker" class="theme-picker">
        <button id="theme-picker-toggle" class="quiet-button icon-button" type="button" aria-label="Choose theme" title="Choose theme" onclick={openThemePicker}>
          <svg aria-hidden="true" viewBox="0 0 24 24"><path d="m14.5 6.5 3 3M5 21c1.7-1.6 1.1-3.1 2.5-4.5s4.1-1 5.5-2.5l7-7a2.12 2.12 0 0 0-3-3l-7 7C8.5 12.5 9 15 7.5 16.5S3.4 18.4 5 21Z" /></svg>
        </button>
        <select id="theme-select" class="theme-select-overlay" aria-label="Select theme" tabindex="-1">
          <option value="blade-runner">Blade Runner</option>
          <option value="minecraft">Minecraft</option>
          <option value="hytale">Hytale</option>
          <option value="clean">Clean Light</option>
          <option value="clean-dark">Clean Dark</option>
          <option value="clean-darker">Clean Darker</option>
          <option value="liquid-glass">Liquid Glass</option>
        </select>
      </div>
    </div>
  </div>
</div>

<main>
  <div class="workspace">
    <nav id="admin-navigation" class="sidebar" aria-label="Administration sections">
      <div class="nav-group" role="group" aria-label="Overview, player statistics, and session map">
        <a class="nav-button active" href="/overview" data-view-target="overview" aria-current="page">Overview</a>
        <a class="nav-button" href="/statistics" data-view-target="statistics">Player Stats</a>
        <a class="nav-button" href="/world-map" data-view-target="world-map">World Map</a>
      </div>
      <div class="nav-group" role="group" aria-label="Users and integrations">
        <a class="nav-button" href="/users" data-view-target="accounts">Users <span id="account-count" class="nav-count">0</span></a>
        <a class="nav-button" href="/links" data-view-target="links">Links <span id="account-link-count" class="nav-count">0</span></a>
        <a class="nav-button" href="/roles" data-view-target="roles">Roles <span id="role-count" class="nav-count">0</span></a>
        <a class="nav-button" href="/servers" data-view-target="servers">Servers <span id="server-count" class="nav-count">0</span></a>
        <a class="nav-button" href="/channels" data-view-target="channels">Channels <span id="channel-count" class="nav-count">0</span></a>
        <a class="nav-button" href="/mappings" data-view-target="discord">Mappings <span id="discord-mapping-count" class="nav-count">0</span></a>
      </div>
      <div class="nav-group" role="group" aria-label="Operations, relay traffic, status, audit log, and settings">
        <a class="nav-button" href="/operations" data-view-target="operations">Operations</a>
        <a class="nav-button" href="/traffic" data-view-target="traffic">Relay Traffic</a>
        <a class="nav-button" href="/status" data-view-target="status">Status</a>
        <a class="nav-button" href="/audit" data-view-target="audit" data-viewer-hide>Audit Log</a>
        <a class="nav-button" href="/settings" data-view-target="settings">Settings</a>
      </div>
    </nav>
    <div class="workspace-content">
      <section id="view-overview" class="view active" aria-label="Overview">
        <section id="stats" class="stats-grid" aria-label="Live activity statistics"></section>
        <p class="muted overview-live-note">Traffic totals include activity observed since this central server started.</p>
        <div class="overview-grid">
          <section class="card" aria-labelledby="overview-players-title">
            <div class="card-heading"><div><h2 id="overview-players-title">Online Players</h2></div><button class="quiet-button" type="button" data-open-view="statistics">Go to Player Stats page</button></div>
            <div id="overview-players" class="item-list overview-list-scroll overview-player-list" aria-live="polite"></div>
          </section>
          <section class="card" aria-labelledby="overview-player-activity-title">
            <div class="card-heading"><div><h2 id="overview-player-activity-title">Recent Player Joins &amp; Leaves</h2></div><button class="quiet-button" type="button" data-open-view="statistics">Go to Player Stats page</button></div>
            <div id="overview-player-activity" class="overview-player-activity" aria-live="polite"></div>
          </section>
          <section class="card overview-trend-panel" aria-labelledby="overview-activity-trend-title">
            <div class="card-heading"><div><h2 id="overview-activity-trend-title">Activity Trend</h2></div><button class="quiet-button" type="button" data-open-view="statistics">Go to Player Stats page</button></div>
            <div id="overview-activity-trend" class="overview-activity-trend" aria-live="polite"></div>
          </section>
          <section class="card" aria-labelledby="overview-servers-title">
            <div class="card-heading"><div><h2 id="overview-servers-title">Server Capacity &amp; Health</h2></div><button class="quiet-button" type="button" data-open-view="servers">Go to Servers page</button></div>
            <div id="overview-servers" class="item-list overview-list-scroll overview-server-list" aria-live="polite"></div>
          </section>
          <section id="overview-discord-panel" class="card" aria-labelledby="overview-discord-title" hidden>
            <div class="card-heading"><div><h2 id="overview-discord-title">Discord Bot</h2></div><button class="quiet-button" type="button" data-open-view="status">Go to Status page</button></div>
            <div id="overview-discord-status" class="item-list"></div>
          </section>
          <section id="overview-audit-panel" class="card" aria-labelledby="overview-audit-title" data-viewer-hide>
            <div class="card-heading"><div><h2 id="overview-audit-title">Recent Audit Log</h2></div><button class="quiet-button" type="button" data-open-view="audit">Go to Audit Log page</button></div>
            <div id="overview-audit" class="overview-audit-list" aria-live="polite"><p class="muted">Waiting for audit entries…</p></div>
          </section>
        </div>
      </section>

      <section id="view-accounts" class="view" aria-label="Users" hidden>
        <div class="resource-grid single-resource-grid">
          <section class="card">
            <div class="card-heading"><div><h2>Users</h2></div><div class="heading-actions resource-heading-actions"><input id="account-filter" type="search" data-table-search="#accounts" data-clear-query-params="user search" placeholder="Search users" aria-label="Search users"><button class="quiet-button" type="button" data-create-resource="account">Create user</button></div></div>
            <div class="table-scroll"><table class="account-identity-table">
              <thead><tr><th>Account ID</th><th>Nickname</th><th>Links</th><th>Roles</th><th>Created</th><th data-actions-column>Actions</th></tr></thead>
              <tbody id="accounts"><tr><td colspan="6" class="muted">Loading users…</td></tr></tbody>
            </table></div>
          </section>
        </div>
      </section>

      <section id="view-links" class="view" aria-label="Links" hidden>
        <div class="resource-grid single-resource-grid">
          <div class="link-user-filter-control page-filter-panel">
            <label for="link-user-filter">Filter links by user</label>
            <select id="link-user-filter" data-filter-clear data-clear-query-params="user"><option value="">All users</option></select>
          </div>
          <details class="card link-panel" open>
            <summary class="card-heading link-panel-summary"><h2>Discord links</h2><span class="heading-actions"><input type="search" data-table-search="#discord-account-links" placeholder="Search Discord links" aria-label="Search Discord links"><button class="quiet-button" type="button" data-create-resource="account-link-discord">Create link</button></span></summary>
            <div class="link-panel-content">
              <div class="table-scroll"><table class="account-identity-table">
                <thead><tr><th>User</th><th>Discord username</th><th>Discord user ID</th><th data-actions-column>Actions</th></tr></thead>
                <tbody id="discord-account-links"><tr><td colspan="4" class="muted">Loading Discord links…</td></tr></tbody>
              </table></div>
            </div>
          </details>
          <details class="card link-panel" open>
            <summary class="card-heading link-panel-summary"><h2>Minecraft links</h2><span class="heading-actions"><input type="search" data-table-search="#minecraft-account-links" placeholder="Search Minecraft links" aria-label="Search Minecraft links"><button class="quiet-button" type="button" data-create-resource="account-link-minecraft">Create link</button></span></summary>
            <div class="link-panel-content">
              <div class="table-scroll"><table class="account-identity-table">
                <thead><tr><th>User</th><th>Minecraft username</th><th>Minecraft UUID</th><th data-actions-column>Actions</th></tr></thead>
                <tbody id="minecraft-account-links"><tr><td colspan="4" class="muted">Loading Minecraft links…</td></tr></tbody>
              </table></div>
            </div>
          </details>
          <details class="card link-panel" open>
            <summary class="card-heading link-panel-summary"><h2>Hytale links</h2><span class="heading-actions"><input type="search" data-table-search="#hytale-account-links" placeholder="Search Hytale links" aria-label="Search Hytale links"><button class="quiet-button" type="button" data-create-resource="account-link-hytale">Create link</button></span></summary>
            <div class="link-panel-content">
              <div class="table-scroll"><table class="account-identity-table">
                <thead><tr><th>User</th><th>Hytale username</th><th>Hytale UUID</th><th data-actions-column>Actions</th></tr></thead>
                <tbody id="hytale-account-links"><tr><td colspan="4" class="muted">Loading Hytale links…</td></tr></tbody>
              </table></div>
            </div>
          </details>
          <details class="card link-panel" open>
            <summary class="card-heading link-panel-summary"><h2>Unofficial platform links</h2><span class="heading-actions"><input type="search" data-table-search="#other-platform-account-links" placeholder="Search platform links" aria-label="Search unofficial platform links"><button class="quiet-button" type="button" data-create-resource="account-link-unofficial">Create link</button></span></summary>
            <div class="link-panel-content">
              <div class="table-scroll"><table class="account-identity-table other-platform-account-table">
                <thead><tr><th>User</th><th>Platform</th><th>External ID</th><th data-actions-column>Actions</th></tr></thead>
                <tbody id="other-platform-account-links"><tr><td colspan="4" class="muted">Loading platform links…</td></tr></tbody>
              </table></div>
            </div>
          </details>
        </div>
      </section>

      <section id="view-servers" class="view" aria-label="Servers" hidden>
        <div class="server-inventory-layout">
          <section class="card">
            <div class="card-heading"><div><h2>Servers</h2></div><div class="heading-actions resource-heading-actions"><input type="search" data-table-search="#servers" placeholder="Search servers" aria-label="Search servers"><button class="quiet-button" type="button" data-create-resource="server">Create server</button></div></div>
            <div class="table-scroll"><table><thead><tr><th>Server ID</th><th>Display Name</th><th>Platform</th><th>Profile picture URL</th><th>Connection</th><th data-actions-column>Actions</th></tr></thead><tbody id="servers"><tr><td colspan="6" class="muted">Loading servers…</td></tr></tbody></table></div>
          </section>
          <aside class="card server-details-panel" aria-labelledby="server-details-title" hidden>
            <div class="card-heading"><div><h2 id="server-details-title">Selected server</h2><p id="server-details-subtitle" class="muted">Select a server to view its live details.</p></div><button class="quiet-button icon-button" type="button" data-close-server-details aria-label="Close server details" title="Close server details" hidden><svg aria-hidden="true" viewBox="0 0 24 24"><path d="M6 6l12 12M18 6L6 18" /></svg></button></div>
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
          </aside>
        </div>
      </section>

      <section id="view-channels" class="view" aria-label="Channels" hidden>
        <div class="resource-grid single-resource-grid">
          <section class="card">
            <div class="card-heading"><div><h2>Channels</h2></div><div class="heading-actions resource-heading-actions"><input type="search" data-table-search="#channels" placeholder="Search channels" aria-label="Search channels"><button class="quiet-button" type="button" data-create-resource="channel">Create channel</button></div></div>
            <div class="table-scroll"><table class="scope-resource-table"><thead><tr><th>Scope</th><th>Channel ID</th><th>Display name</th><th data-actions-column>Actions</th></tr></thead><tbody id="channels"><tr><td colspan="4" class="muted">Loading channels…</td></tr></tbody></table></div>
          </section>
        </div>
      </section>

      <section id="view-roles" class="view" aria-label="Roles" hidden>
        <div class="resource-grid single-resource-grid">
          <section class="card"><div class="card-heading"><div><h2>Defined roles</h2></div><div class="heading-actions resource-heading-actions"><input type="search" data-table-search="#roles" placeholder="Search roles" aria-label="Search roles"><button class="quiet-button" type="button" data-create-resource="role">Create role</button></div></div>
            <div class="table-scroll"><table class="scope-resource-table"><thead><tr><th>Scope</th><th>Role ID</th><th>Display name</th><th>Color</th><th>Priority</th><th>Parent role</th><th data-actions-column>Actions</th></tr></thead><tbody id="roles"><tr><td colspan="7" class="muted">Loading roles…</td></tr></tbody></table></div>
          </section>
          <section class="card role-hierarchy-card"><div class="card-heading"><div><h2>Role tree</h2></div></div>
            <div id="role-hierarchy" class="role-tree-container" aria-live="polite"><p class="empty-state">Loading role hierarchy…</p></div>
          </section>
        </div>
      </section>

      <section id="view-discord" class="view" aria-label="Mappings" hidden>
        <div class="resource-grid single-resource-grid">
          <div class="discord-mapping-list">
            <section class="card"><div class="card-heading"><div><h2>Channel mappings</h2></div><div class="heading-actions resource-heading-actions"><input type="search" data-table-search="#channel-mappings" placeholder="Search channel mappings" aria-label="Search channel mappings"><button class="quiet-button" type="button" data-create-resource="channel-mapping">Create mapping</button></div></div>
              <div class="table-scroll"><table class="discord-mapping-table"><thead><tr><th>Channel</th><th>Discord channel ID</th><th data-actions-column>Actions</th></tr></thead><tbody id="channel-mappings"><tr><td colspan="3" class="muted">Loading mappings…</td></tr></tbody></table></div>
            </section>
            <section class="card"><div class="card-heading"><div><h2>Role mappings</h2></div><div class="heading-actions resource-heading-actions"><input type="search" data-table-search="#discord-role-mappings" placeholder="Search role mappings" aria-label="Search role mappings"><button class="quiet-button" type="button" data-create-resource="role-mapping">Create mapping</button></div></div>
              <div class="table-scroll"><table class="discord-mapping-table"><thead><tr><th>Role</th><th>Discord role ID</th><th data-actions-column>Actions</th></tr></thead><tbody id="discord-role-mappings"><tr><td colspan="3" class="muted">Loading mappings…</td></tr></tbody></table></div>
            </section>
          </div>
        </div>
      </section>

      <section id="view-operations" class="view" aria-label="Operations" hidden>
        <div class="management-grid">
          <section class="card"><div class="card-heading"><div><h2>Send message</h2></div></div>
            <form class="action-form operation-form" data-action="chat.say"><label>Channel<select name="channel" required><option value="">Loading channels…</option></select></label><label>Message<textarea name="message" rows="4" maxlength="2000" required></textarea></label><button type="submit">Send message</button></form>
          </section>
          <section class="card"><div class="card-heading"><div><h2>Broadcast event</h2></div></div>
            <form class="action-form operation-form" data-action="event.broadcast"><label>Event type<select name="type" required><option value="join">Join</option><option value="leave">Leave</option><option value="death">Death</option><option value="advancement">Advancement</option></select></label><label>Channel<select name="channel" required><option value="">Loading channels…</option></select></label><label>Event details<textarea name="details" rows="4" required></textarea></label><button type="submit">Broadcast event</button></form>
          </section>
        </div>
      </section>

      <section id="view-audit" class="view" aria-label="Audit Log" hidden>
        <section class="card audit-log-card">
          <div class="card-heading">
            <div><h2>Recent actions</h2><p id="audit-status" class="muted" role="status" aria-live="polite">Select Audit Log to load recent actions.</p></div>
            <div class="heading-actions"><span class="muted">Retained for 180 days</span><button id="refresh-audit" class="quiet-button" type="button">Refresh</button></div>
          </div>
          <div class="table-scroll audit-log-table-scroll"><table>
            <thead><tr><th>Time</th><th>Action</th><th>Target</th><th>Outcome</th><th>Operator</th><th>Source</th></tr></thead>
            <tbody id="audit-entries"><tr><td colspan="6" class="muted">Loading audit history…</td></tr></tbody>
          </table></div>
        </section>
      </section>

      <section id="view-status" class="view" aria-label="Status" hidden>
        <div class="settings-layout">
          <section class="card status-panel" aria-labelledby="discord-deliveries-title">
            <div class="card-heading">
              <div><h2 id="discord-deliveries-title">Webhook delivery status</h2><p class="muted">Recent delivery attempts and retries; message bodies are not stored.</p></div>
              <button id="refresh-discord-deliveries" class="quiet-button" type="button">Refresh</button>
            </div>
            <p id="discord-deliveries-status" class="muted" role="status" aria-live="polite">Select Status to load delivery history.</p>
            <div id="discord-deliveries" class="discord-delivery-list"></div>
          </section>
          <section class="card status-panel" aria-labelledby="discord-diagnostics-title">
            <div class="card-heading"><div><h2 id="discord-diagnostics-title">Discord diagnostics</h2><p class="muted">Recent permission and integration warnings with setup guidance.</p></div></div>
            <div id="discord-diagnostics" class="discord-diagnostic-list" aria-live="polite"></div>
          </section>
        </div>
      </section>

      <section id="view-traffic" class="view" aria-label="Relay Traffic" hidden>
        <div class="relay-traffic-layout">
          <section class="card" aria-labelledby="relay-traffic-list-title">
            <div class="card-heading"><div><h2 id="relay-traffic-list-title">Messages</h2><p id="relay-traffic-status" class="muted" role="status" aria-live="polite">Waiting for relay messages…</p><p class="muted">Most recent messages appear first.</p></div></div>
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
          </section>
          <aside class="card relay-traffic-details-panel" aria-labelledby="relay-traffic-details-title">
            <div class="card-heading"><div><h2 id="relay-traffic-details-title">Message data</h2></div></div>
            <p id="relay-traffic-detail-meta" class="muted" role="status">Select a message to inspect its data.</p>
            <pre id="relay-traffic-details" hidden></pre>
          </aside>
        </div>
      </section>

      <section id="view-settings" class="view" aria-label="Settings" hidden>
        <div class="settings-layout">
          <form id="central-settings-form" class="action-form settings-form" data-action="central.settings.save" data-viewer-hide>
            <section class="card settings-panel" aria-labelledby="central-server-settings-title">
              <div class="card-heading">
                <div><h2 id="central-server-settings-title">Central Server</h2></div>
                <div class="filter-info settings-info">
                  <button type="button" class="filter-info-button" aria-label="Central Server settings information" aria-describedby="central-settings-tooltip">
                    <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M12 16v-4m0-4h.01M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0Z" /></svg>
                  </button>
                  <span id="central-settings-tooltip" class="filter-info-tooltip" role="tooltip">
                    <span id="central-environment-notice"></span>
                    <span>Saving Central Server settings restarts the server to apply listener changes. Update game-server URLs after changing the WebSocket port. In Docker Compose, update the published mapping and recreate the container after changing a port.</span>
                  </span>
                </div>
              </div>
              <label for="central-server-name">Server Name
                <input id="central-server-name" name="serverName" maxlength="64" autocomplete="off" required>
              </label>
              <label for="central-server-id">Server ID
                <input id="central-server-id" name="serverId" pattern="[a-z0-9]+(?:-[a-z0-9]+)*" autocomplete="off" required>
              </label>
              <label for="websocket-path">WebSocket path
                <input id="websocket-path" name="websocketPath" autocomplete="off" placeholder="/baseline">
              </label>
              <label for="web-admin-port">Web Admin port
                <input id="web-admin-port" name="webAdminPort" type="number" min="1" max="65535" required>
              </label>
              <label for="websocket-port">WebSocket port
                <input id="websocket-port" name="websocketPort" type="number" min="1" max="65535" required>
              </label>
              <label for="web-admin-logo">Favicon and header logo URL
                <input id="web-admin-logo" name="webAdminLogo" type="text" maxlength="2048" autocomplete="url" required>
              </label>
              <button type="submit">Save settings</button>
              <p id="central-settings-status" class="settings-save-status" role="status" aria-live="polite" hidden></p>
            </section>
          </form>
          <form id="discord-settings-form" class="action-form settings-form" data-action="discord.settings.save" data-viewer-hide>
            <section class="card settings-panel" aria-labelledby="discord-settings-title">
              <div class="card-heading">
                <div><h2 id="discord-settings-title">Discord</h2></div>
                <div class="filter-info settings-info">
                  <button type="button" class="filter-info-button" aria-label="Discord settings information" aria-describedby="discord-settings-tooltip">
                    <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M12 16v-4m0-4h.01M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0Z" /></svg>
                  </button>
                  <span id="discord-settings-tooltip" class="filter-info-tooltip" role="tooltip">
                    <span id="discord-environment-notice"></span>
                    <span>A stored bot token is represented by 20 asterisks. Saving the unchanged mask keeps it; clear the field to remove the token or enter a replacement. The token is never returned to the browser.</span>
                  </span>
                </div>
              </div>
              <label for="discord-enabled">Discord integration
                <select id="discord-enabled" name="discordEnabled" required>
                  <option value="false">Disabled</option>
                  <option value="true">Enabled</option>
                </select>
              </label>
              <div id="discord-optional-settings">
                <label for="discord-token">Discord bot token
                  <span class="discord-token-field">
                    <input id="discord-token" name="discordToken" type="password" autocomplete="new-password" placeholder="Enter a new token to replace the stored token">
                    <button id="clear-discord-token" class="quiet-button discord-token-clear" type="button" aria-label="Clear Discord bot token" title="Clear Discord bot token">
                      <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M3 6h18M8 6V4h8v2m-11 0 1 14h10l1-14M10 11v5m4-5v5" /></svg>
                    </button>
                  </span>
                </label>
                <label for="discord-guild-id">Discord server (guild) ID
                  <input id="discord-guild-id" name="discordGuildId" inputmode="numeric" autocomplete="off">
                </label>
                <label for="discord-admin-user-ids">Discord admin user IDs
                  <textarea id="discord-admin-user-ids" name="discordAdminUserIds" rows="3" placeholder="One or more numeric IDs, separated by commas"></textarea>
                </label>
                <label for="discord-log-channel-id">Optional Discord log channel ID
                  <input id="discord-log-channel-id" name="discordLogChannelId" inputmode="numeric" autocomplete="off">
                </label>
                <label for="discord-status-category-id">Optional Discord status category ID
                  <input id="discord-status-category-id" name="discordStatusCategoryId" inputmode="numeric" autocomplete="off">
                </label>
              </div>
              <button type="submit">Save settings</button>
              <p id="discord-settings-status" class="settings-save-status" role="status" aria-live="polite" hidden></p>
            </section>
          </form>
        </div>
      </section>

      <section id="view-statistics" class="view" aria-label="Player Stats" hidden>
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
        <section class="card statistics-chart-card" aria-labelledby="statistics-activity-title">
          <div class="card-heading"><div><h2 id="statistics-activity-title">Joins and active players</h2><p class="muted">Hourly for periods up to 24 hours; daily for longer periods, UTC.</p></div></div>
          <div id="statistics-activity" class="activity-chart" aria-label="Player joins and activity by time bucket"></div>
        </section>
        <div class="management-grid statistics-tables">
          <section class="card" aria-labelledby="statistics-server-title">
            <div class="card-heading"><div><h2 id="statistics-server-title">Server engagement</h2><p class="muted">Unique players, sessions, and play time.</p></div></div>
            <div class="table-scroll"><table><thead><tr><th>Server</th><th data-general-statistics>Unique</th><th>Sessions</th><th>Play time</th></tr></thead>
              <tbody id="statistics-server-engagement"><tr><td colspan="4" class="muted">Loading statistics…</td></tr></tbody></table></div>
          </section>
          <section id="statistics-live-card" class="card" aria-labelledby="statistics-live-title">
            <div class="card-heading"><div><h2 id="statistics-live-title">Live players</h2><p class="muted">Player and connected-server counts are separate.</p></div></div>
            <div class="table-scroll"><table><thead><tr><th>Server</th><th>Players</th><th>Connection</th></tr></thead>
              <tbody id="statistics-live-servers"><tr><td colspan="3" class="muted">Loading live counts…</td></tr></tbody></table></div>
          </section>
          <section id="statistics-active-player-card" class="card" aria-labelledby="statistics-active-player-title" hidden>
            <div class="card-heading"><div><h2 id="statistics-active-player-title">Active Player State</h2><p class="muted">Current session state for the selected player.</p></div></div>
            <p id="statistics-active-player-state" class="empty-state" role="status" aria-live="polite"></p>
          </section>
          <section id="statistics-chat-volume-card" class="card" aria-labelledby="statistics-volume-title">
            <div class="card-heading"><div><h2 id="statistics-volume-title">Chat and relay volume</h2><p class="muted">Counts only; message bodies and private messages are not retained.</p></div></div>
            <div class="table-scroll"><table><thead><tr><th>Server</th><th>Platform</th><th>Messages</th><th>Fan-out failures</th></tr></thead>
              <tbody id="statistics-chat-volume"><tr><td colspan="4" class="muted">Loading volume…</td></tr></tbody></table></div>
          </section>
        </div>
      </section>

      <section id="view-world-map" class="view" aria-label="World Map" hidden>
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
            <svg id="world-map-svg" class="world-map-svg" viewBox="0 0 512 512" role="img"
                 aria-labelledby="world-map-svg-title world-map-svg-description"></svg>
            <p class="world-map-attribution"><a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer">© OpenStreetMap contributors</a></p>
          </section>
          <section class="card" aria-labelledby="world-map-locations-title">
            <div class="card-heading"><div><h2 id="world-map-locations-title">Session locations</h2><p class="muted">Locations are grouped by rounded coordinates.</p></div></div>
            <ul id="world-map-locations" class="world-map-location-list">
              <li class="empty-state">Locations will appear here after geolocation completes.</li>
            </ul>
          </section>
        </div>
      </section>
    </div>
  </div>
  <datalist id="server-options"></datalist>
  <datalist id="scope-options"><option value="*"></option></datalist>
  <datalist id="channel-options"></datalist>
  <datalist id="role-options"></datalist>
</main>
<dialog id="association-dialog" class="association-dialog" aria-label="Add account association"></dialog>
<dialog id="account-merge-dialog" class="association-dialog" aria-labelledby="account-merge-title"></dialog>
<dialog id="server-token-dialog" class="association-dialog" aria-labelledby="server-token-title">
  <form method="dialog" class="token-dialog-content">
    <h2 id="server-token-title">Server token reset</h2>
    <input id="server-token-value" type="text" readonly aria-label="New server token">
    <div class="dialog-actions"><button id="copy-server-token" type="button">Copy token</button><button class="quiet-button">Close</button></div>
  </form>
</dialog>
<div id="toast" role="status" aria-live="polite"></div>
