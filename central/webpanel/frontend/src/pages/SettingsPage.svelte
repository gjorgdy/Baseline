<script lang="ts">
  import { onMount } from "svelte";
  import InfoTooltip from "../components/InfoTooltip.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";
  import ActionForm from "../components/ActionForm.svelte";

  const tokenMask = "********************";
  const centralEnvironmentFields = [
    ["serverName", "CENTRAL_SERVER_NAME"], ["serverId", "CENTRAL_SERVER_ID"],
    ["websocketPath", "WEBSOCKET_PATH"], ["webAdminPort", "WEB_ADMIN_PORT"],
    ["websocketPort", "WEBSOCKET_PORT"], ["webAdminLogo", "WEB_ADMIN_LOGO"]
  ];
  const discordEnvironmentFields = [
    ["discordEnabled", "DISCORD_ENABLED"], ["discordToken", "DISCORD_TOKEN"],
    ["discordGuildId", "DISCORD_GUILD_ID"], ["discordAdminUserIds", "DISCORD_ADMIN_USER_IDS"],
    ["discordLogChannelId", "DISCORD_LOG_CHANNEL_ID"], ["discordStatusCategoryId", "DISCORD_STATUS_CATEGORY_ID"]
  ];
  let { active, settings, loadStatus, saveStatus, viewerMode } = $props<{
    active: boolean;
    settings: any;
    loadStatus: string;
    saveStatus: { central: string; discord: string };
    viewerMode: boolean;
  }>();
  let central = $state({ serverName: "Baseline", serverId: "baseline", websocketPath: "/baseline",
    webAdminPort: "80", websocketPort: "25579", webAdminLogo: "./assets/favicon.png" });
  let discord = $state({ discordEnabled: "false", discordToken: "", discordGuildId: "",
    discordAdminUserIds: "", discordLogChannelId: "", discordStatusCategoryId: "" });
  let tokenIsMasked = $state(false);

  const centralManagedVariables = $derived(centralEnvironmentFields
    .filter(([field]) => settings?.centralEnvironmentManaged?.[field] === true)
    .map(([, variable]) => variable));
  const discordManagedVariables = $derived(discordEnvironmentFields
    .filter(([field]) => settings?.discordEnvironmentManaged?.[field] === true)
    .map(([, variable]) => variable));

  $effect(() => {
    if (!settings) return;
    central = {
      serverName: settings.serverName || "Baseline",
      serverId: settings.serverId || "baseline",
      websocketPath: settings.websocketPath || "/baseline",
      webAdminPort: String(settings.webAdminPort || 80),
      websocketPort: String(settings.websocketPort || 25579),
      webAdminLogo: settings.webAdminLogo || "./assets/favicon.png"
    };
    discord = {
      discordEnabled: String(settings.discordEnabled),
      discordToken: settings.discordTokenConfigured ? tokenMask : "",
      discordGuildId: settings.discordGuildId || "",
      discordAdminUserIds: settings.discordAdminUserIds || "",
      discordLogChannelId: settings.discordLogChannelId || "",
      discordStatusCategoryId: settings.discordStatusCategoryId || ""
    };
    tokenIsMasked = settings.discordTokenConfigured === true;
  });

  onMount(() => {
    const handleSettingsSaved = event => {
      if (event.detail.action === "discord.settings.save" && discord.discordToken.trim()) {
        discord.discordToken = tokenMask;
        tokenIsMasked = true;
      }
    };
    document.addEventListener("baseline-admin-settings-saved", handleSettingsSaved);
    return () => document.removeEventListener("baseline-admin-settings-saved", handleSettingsSaved);
  });

  function clearToken(event: MouseEvent) {
    discord.discordToken = "";
    tokenIsMasked = false;
    (event.currentTarget as HTMLElement).closest("label")?.querySelector("input")?.focus();
  }

  function updateToken(event: Event) {
    discord.discordToken = (event.currentTarget as HTMLInputElement).value;
    tokenIsMasked = false;
  }

</script>

<Page viewId="view-settings" title="Settings" {active}>
  <div class="settings-layout">
    <ActionForm id="central-settings-form" className="action-form settings-form" action="central.settings.save" viewerHide hidden={viewerMode}>
      <Panel title="Central Server" titleId="central-server-settings-title" panelClass="settings-panel">
        {#snippet actions()}
          <InfoTooltip wrapperClass="filter-info settings-info" label="Central Server settings information" tooltipId="central-settings-tooltip">
            <span id="central-environment-notice">{centralManagedVariables.length
              ? `The following fields are disabled because they are assigned outside the panel: ${centralManagedVariables.join(", ")}. These values take precedence over settings saved here; edit the corresponding environment or launch arguments to change them.`
              : "Central Server settings can be managed here or assigned through CENTRAL_SERVER_NAME, CENTRAL_SERVER_ID, WEBSOCKET_PATH, WEB_ADMIN_PORT, WEBSOCKET_PORT, and WEB_ADMIN_LOGO environment variables."}</span>
            <span>Saving Central Server settings restarts the server to apply listener changes. Update game-server URLs after changing the WebSocket port. In Docker Compose, update the published mapping and recreate the container after changing a port.</span>
          </InfoTooltip>
        {/snippet}
        <label for="central-server-name">Server Name
          <input id="central-server-name" name="serverName" bind:value={central.serverName} disabled={settings?.centralEnvironmentManaged?.serverName === true} maxlength="64" autocomplete="off" required>
        </label>
        <label for="central-server-id">Server ID
          <input id="central-server-id" name="serverId" bind:value={central.serverId} disabled={settings?.centralEnvironmentManaged?.serverId === true} pattern="[a-z0-9]+(?:-[a-z0-9]+)*" autocomplete="off" required>
        </label>
        <label for="websocket-path">WebSocket path
          <input id="websocket-path" name="websocketPath" bind:value={central.websocketPath} disabled={settings?.centralEnvironmentManaged?.websocketPath === true} autocomplete="off" placeholder="/baseline">
        </label>
        <label for="web-admin-port">Web Admin port
          <input id="web-admin-port" name="webAdminPort" bind:value={central.webAdminPort} disabled={settings?.centralEnvironmentManaged?.webAdminPort === true} type="number" min="1" max="65535" required>
        </label>
        <label for="websocket-port">WebSocket port
          <input id="websocket-port" name="websocketPort" bind:value={central.websocketPort} disabled={settings?.centralEnvironmentManaged?.websocketPort === true} type="number" min="1" max="65535" required>
        </label>
        <label for="web-admin-logo">Favicon and header logo URL
          <input id="web-admin-logo" name="webAdminLogo" bind:value={central.webAdminLogo} disabled={settings?.centralEnvironmentManaged?.webAdminLogo === true} type="text" maxlength="2048" autocomplete="url" required>
        </label>
        <button type="submit">Save settings</button>
        <p id="central-settings-status" class="settings-save-status" role="status" aria-live="polite" hidden={!loadStatus && !saveStatus.central}>{saveStatus.central || loadStatus}</p>
      </Panel>
    </ActionForm>
    <ActionForm id="discord-settings-form" className="action-form settings-form" action="discord.settings.save" viewerHide hidden={viewerMode}>
      <Panel title="Discord" titleId="discord-settings-title" panelClass="settings-panel">
        {#snippet actions()}
          <InfoTooltip wrapperClass="filter-info settings-info" label="Discord settings information" tooltipId="discord-settings-tooltip">
            <span id="discord-environment-notice">{discordManagedVariables.length
              ? `The following fields are disabled because they are assigned in the environment: ${discordManagedVariables.join(", ")}. Environment values take precedence over settings saved here; edit the corresponding values in .env to change them.`
              : "Discord settings can be managed here or assigned through DISCORD_* environment variables."}</span>
            <span>A stored bot token is represented by 20 asterisks. Saving the unchanged mask keeps it; clear the field to remove the token or enter a replacement. The token is never returned to the browser.</span>
          </InfoTooltip>
        {/snippet}
        <label for="discord-enabled">Discord integration
          <select id="discord-enabled" name="discordEnabled" bind:value={discord.discordEnabled} disabled={settings?.discordEnvironmentManaged?.discordEnabled === true} required>
            <option value="false">Disabled</option>
            <option value="true">Enabled</option>
          </select>
        </label>
        <div id="discord-optional-settings" hidden={discord.discordEnabled !== "true"}>
          <label for="discord-token">Discord bot token
            <span class="discord-token-field">
              <input id="discord-token" name="discordToken" type={tokenIsMasked ? "text" : "password"} value={discord.discordToken} oninput={updateToken} disabled={settings?.discordEnvironmentManaged?.discordToken === true} autocomplete="new-password" placeholder="Enter a new token to replace the stored token">
              <button id="clear-discord-token" class="quiet-button discord-token-clear" type="button" aria-label="Clear Discord bot token" title="Clear Discord bot token" disabled={settings?.discordEnvironmentManaged?.discordToken === true} onclick={clearToken}>
                <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M3 6h18M8 6V4h8v2m-11 0 1 14h10l1-14M10 11v5m4-5v5" /></svg>
              </button>
            </span>
          </label>
          <label for="discord-guild-id">Discord server (guild) ID
            <input id="discord-guild-id" name="discordGuildId" bind:value={discord.discordGuildId} disabled={settings?.discordEnvironmentManaged?.discordGuildId === true} inputmode="numeric" autocomplete="off">
          </label>
          <label for="discord-admin-user-ids">Discord admin user IDs
            <textarea id="discord-admin-user-ids" name="discordAdminUserIds" bind:value={discord.discordAdminUserIds} disabled={settings?.discordEnvironmentManaged?.discordAdminUserIds === true} rows="3" placeholder="One or more numeric IDs, separated by commas"></textarea>
          </label>
          <label for="discord-log-channel-id">Optional Discord log channel ID
            <input id="discord-log-channel-id" name="discordLogChannelId" bind:value={discord.discordLogChannelId} disabled={settings?.discordEnvironmentManaged?.discordLogChannelId === true} inputmode="numeric" autocomplete="off">
          </label>
          <label for="discord-status-category-id">Optional Discord status category ID
            <input id="discord-status-category-id" name="discordStatusCategoryId" bind:value={discord.discordStatusCategoryId} disabled={settings?.discordEnvironmentManaged?.discordStatusCategoryId === true} inputmode="numeric" autocomplete="off">
          </label>
        </div>
        <button type="submit">Save settings</button>
        <p id="discord-settings-status" class="settings-save-status" role="status" aria-live="polite" hidden={!loadStatus && !saveStatus.discord}>{saveStatus.discord || loadStatus}</p>
      </Panel>
    </ActionForm>
  </div>
</Page>