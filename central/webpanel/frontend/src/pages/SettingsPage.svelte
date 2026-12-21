<script lang="ts">
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<section id="view-settings" class="view" class:active aria-label="Settings" hidden={!active}>
  <div class="settings-layout">
    <form id="central-settings-form" class="action-form settings-form" data-action="central.settings.save" data-viewer-hide>
      <Panel title="Central Server" titleId="central-server-settings-title" panelClass="settings-panel">
        {#snippet actions()}
          <div class="filter-info settings-info">
            <button type="button" class="filter-info-button" aria-label="Central Server settings information" aria-describedby="central-settings-tooltip">
              <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M12 16v-4m0-4h.01M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0Z" /></svg>
            </button>
            <span id="central-settings-tooltip" class="filter-info-tooltip" role="tooltip">
              <span id="central-environment-notice"></span>
              <span>Saving Central Server settings restarts the server to apply listener changes. Update game-server URLs after changing the WebSocket port. In Docker Compose, update the published mapping and recreate the container after changing a port.</span>
            </span>
          </div>
        {/snippet}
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
      </Panel>
    </form>
    <form id="discord-settings-form" class="action-form settings-form" data-action="discord.settings.save" data-viewer-hide>
      <Panel title="Discord" titleId="discord-settings-title" panelClass="settings-panel">
        {#snippet actions()}
          <div class="filter-info settings-info">
            <button type="button" class="filter-info-button" aria-label="Discord settings information" aria-describedby="discord-settings-tooltip">
              <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M12 16v-4m0-4h.01M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0Z" /></svg>
            </button>
            <span id="discord-settings-tooltip" class="filter-info-tooltip" role="tooltip">
              <span id="discord-environment-notice"></span>
              <span>A stored bot token is represented by 20 asterisks. Saving the unchanged mask keeps it; clear the field to remove the token or enter a replacement. The token is never returned to the browser.</span>
            </span>
          </div>
        {/snippet}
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
      </Panel>
    </form>
  </div>
</section>