<script lang="ts">
  import { onMount, tick } from "svelte";
  import DataTable from "../components/DataTable.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";
  import ResourceTableActions from "../components/ResourceTableActions.svelte";
  import ActionForm from "../components/ActionForm.svelte";

  let { active, servers, selectedServerId, viewerMode, draftOpen, onSelectServer, onRecordAction,
    onStartDraft, onCancelDraft } = $props<{
    active: boolean;
    servers: any[];
    selectedServerId: string;
    viewerMode: boolean;
    draftOpen: boolean;
    onSelectServer: (serverId: string) => void;
    onRecordAction: (action: string, fields: Record<string, string>, confirmation?: string) => void;
    onStartDraft: () => void;
    onCancelDraft: () => void;
  }>();
  let search = $state("");
  let editValues = $state<Record<string, string>>({});

  const selectedServer = $derived(servers.find(server => server.id === selectedServerId));
  const filteredServers = $derived(servers.filter(server =>
    [server.id, server.name, server.platform, server.profilePictureUrl]
      .join(" ").toLowerCase().includes(search.toLowerCase())));

  onMount(() => {
    const onActionCompleted = event => {
      if (event.detail.succeeded && event.detail.action === "server.update") editValues = {};
    };
    document.addEventListener("baseline-admin-action-completed", onActionCompleted);
    return () => document.removeEventListener("baseline-admin-action-completed", onActionCompleted);
  });

  function formId(serverId: string) {
    return `server-edit-${encodeURIComponent(serverId)}`;
  }

  function valueFor(key: string, initialValue: unknown) {
    return editValues[key] ?? String(initialValue ?? "");
  }

  function updateEditValue(key: string, event: Event) {
    editValues = { ...editValues, [key]: (event.currentTarget as HTMLInputElement).value };
  }

  function setServerSearch(value: string) {
    search = value;
  }

  function cancelDraft(event: MouseEvent) {
    event.stopPropagation();
    onCancelDraft();
  }

  async function createDraft() {
    if (viewerMode) return;
    onStartDraft();
    await tick();
    document.querySelector<HTMLElement>('[data-draft-kind="server"] input:not([type=hidden])')?.focus();
  }

  function runAction(event: MouseEvent, action: string, fields: Record<string, string>, confirmation?: string) {
    event.stopPropagation();
    onRecordAction(action, fields, confirmation);
  }

  function formatPlatform(platform: string | null | undefined) {
    return platform ? `${platform.charAt(0).toUpperCase()}${platform.slice(1)}` : "Unknown";
  }

  function formatUptime(uptimeSeconds: number) {
    const totalSeconds = Math.max(0, Math.floor(uptimeSeconds || 0));
    const days = Math.floor(totalSeconds / 86400);
    const hours = Math.floor(totalSeconds % 86400 / 3600);
    const minutes = Math.floor(totalSeconds % 3600 / 60);
    const parts = [];
    if (days) parts.push(`${days}d`);
    if (hours || days) parts.push(`${hours}h`);
    parts.push(`${minutes}m`);
    return parts.join(" ");
  }
</script>

<Page viewId="view-servers" title="Servers" {active}>
  <div class="server-inventory-layout">
    <Panel title="Servers" titleId="servers-title">
      {#snippet actions()}
        <ResourceTableActions searchTarget="#servers" searchPlaceholder="Search servers" searchLabel="Search servers" createResource="server" createLabel="Create server" searchValue={search} onSearch={setServerSearch} onCreate={createDraft} createDisabled={viewerMode} createHidden={viewerMode} />
      {/snippet}
      <DataTable>
        {#snippet header()}
          <tr><th>Server ID</th><th>Display Name</th><th>Platform</th><th>Profile picture URL</th><th>Connection</th><th data-actions-column hidden={viewerMode}>Actions</th></tr>
        {/snippet}
        <tbody id="servers">
          {#if filteredServers.length}
            {#each filteredServers as server (server.id)}
            {@const editId = formId(server.id)}
            {@const selected = server.id === selectedServerId}
            <tr class:selected-row={selected}>
              <td class="account-id"><button class="record-select" type="button" data-server-id={server.id}
                    aria-pressed={selected} onclick={(event) => { event.stopPropagation(); onSelectServer(server.id); }}>{server.id}</button></td>
              <td>
                <input class="resource-edit-input" type="text" name="displayName" form={editId}
                       value={valueFor(`${server.id}:displayName`, server.name)} data-initial-value={server.name}
                       aria-label="Server display name" maxlength="128" required
                       disabled={viewerMode}
                       oninput={(event) => updateEditValue(`${server.id}:displayName`, event)}>
              </td>
              <td class={server.platform ? "" : "muted"}>{formatPlatform(server.platform)}</td>
              <td><input class="resource-edit-input" type="url" name="profilePictureUrl" form={editId}
                         value={valueFor(`${server.id}:profilePictureUrl`, server.profilePictureUrl)}
                         data-initial-value={server.profilePictureUrl || ""} aria-label="Profile picture URL" maxlength="2048"
                         disabled={viewerMode}
                         oninput={(event) => updateEditValue(`${server.id}:profilePictureUrl`, event)}></td>
              <td><span class={server.online ? "status online" : "status offline"}>{server.online ? "Online" : "Offline"}</span></td>
              <td hidden={viewerMode}>
                <div class="server-actions">
                  <ActionForm id={editId} className="resource-edit-form" action="server.update">
                    <input type="hidden" name="serverId" value={server.id}>
                    <button class="small-button" type="submit">Save</button>
                  </ActionForm>
                  <button class="quiet-button small-button" type="button" data-action="server.token" hidden={viewerMode}
                          data-fields={JSON.stringify({ serverId: server.id })}
                          data-confirm={`Reset the connection token for ${server.name}?`} disabled={viewerMode}
                          onclick={(event) => runAction(event, "server.token", { serverId: server.id }, `Reset the connection token for ${server.name}?`)}>Reset token</button>
                  <button class="quiet-button small-button destructive-button" type="button" data-action="server.delete" hidden={viewerMode}
                          data-fields={JSON.stringify({ serverId: server.id })}
                          data-confirm={`Permanently delete server ${server.name}? This removes its scoped roles, assignments, player sessions, and relay-volume history.`}
                          disabled={viewerMode || server.online}
                          title={server.online ? "Disconnect this server before deleting it" : undefined}
                          aria-label={server.online ? `Delete ${server.name} after disconnecting it` : undefined}
                          onclick={(event) => runAction(event, "server.delete", { serverId: server.id },
                            `Permanently delete server ${server.name}? This removes its scoped roles, assignments, player sessions, and relay-volume history.`)}>Delete</button>
                </div>
              </td>
            </tr>
            {/each}
          {:else if servers.length && search}
            <tr><td colspan="6" class="muted">No matching servers.</td></tr>
          {:else if !servers.length && !draftOpen}
            <tr><td colspan="6" class="muted">No servers have been registered.</td></tr>
          {/if}
          {#if draftOpen && !viewerMode}
            {@const newServerFormId = "server-register-draft"}
            <tr class="draft-row">
              <td><input class="resource-edit-input" type="text" name="serverId" form={newServerFormId} aria-label="Server ID" required></td>
              <td><input class="resource-edit-input" type="text" name="displayName" form={newServerFormId} aria-label="Server display name" maxlength="128" required></td>
              <td class="muted">Assigned on connection</td>
              <td><input class="resource-edit-input" type="url" name="profilePictureUrl" form={newServerFormId} aria-label="Profile picture URL" maxlength="2048"></td>
              <td class="muted">Not connected</td>
              <td><div class="server-actions"><ActionForm id={newServerFormId} className="resource-edit-form" action="server.register" draftKind="server"><button class="small-button" type="submit">Create</button></ActionForm><button class="quiet-button small-button" type="button" data-cancel-draft="server" onclick={cancelDraft}>Cancel</button></div></td>
            </tr>
          {/if}
        </tbody>
      </DataTable>
    </Panel>
    <Panel element="aside" title={selectedServer?.name || "Selected server"} titleId="server-details-title" panelClass="server-details-panel" hidden={!selectedServer}>
      {#snippet headingDetails()}
        <p id="server-details-subtitle" class="muted">{selectedServer?.id || "Select a server to view its live details."}</p>
      {/snippet}
      {#snippet actions()}
        {#if selectedServer}
          <button class="quiet-button icon-button" type="button" data-close-server-details aria-label="Close server details" title="Close server details" onclick={(event) => { event.stopPropagation(); onSelectServer(selectedServer.id); }}><svg aria-hidden="true" viewBox="0 0 24 24"><path d="M6 6l12 12M18 6L6 18" /></svg></button>
        {/if}
      {/snippet}
      <p id="server-details-empty" class="empty-state" hidden={Boolean(selectedServer)}>No server selected.</p>
      <div id="server-details-content" hidden={!selectedServer}>
      {#if selectedServer}
        {@const liveStatus = selectedServer.liveStatus}
        {@const onlineUsers = liveStatus?.online_users || []}
        {@const onlineUserDetails = liveStatus?.online_user_details || onlineUsers.map(userId => ({ nickname: userId }))}
        {@const whitelistedPlayers = selectedServer.whitelistedPlayers || []}
        <div id="server-detail-content">
          <div class="server-detail-metrics">
            <div><span>Users online</span><strong id="server-online-count">{liveStatus ? onlineUsers.length : selectedServer.online ? "—" : "0"}</strong></div>
            <div><span>Uptime</span><strong id="server-uptime">{liveStatus ? formatUptime(liveStatus.uptimeSeconds) : selectedServer.online ? "Waiting for telemetry" : "Offline"}</strong></div>
          </div>
          <section class="server-detail-group" aria-labelledby="online-players-title">
            <h3 id="online-players-title">Online users</h3>
            <div id="server-online-players" class="server-player-list">
              {#if liveStatus}
                {#if onlineUserDetails.length}
                  {#each onlineUserDetails as user, index (`${index}-${user.nickname}`)}<div class="server-player-row">{user.nickname || "Unknown user"}</div>{/each}
                {:else}<p class="muted">No linked users are online.</p>{/if}
              {:else}<p class="muted">{selectedServer.online ? "Waiting for live user data…" : "Server is offline."}</p>{/if}
            </div>
          </section>
          <section class="server-detail-group" aria-labelledby="whitelisted-players-title">
            <h3 id="whitelisted-players-title">Whitelisted players <span id="server-whitelist-count" class="muted">({whitelistedPlayers.length})</span></h3>
            <div id="server-whitelisted-players" class="server-player-list">
              {#if whitelistedPlayers.length}
                {#each whitelistedPlayers as player (player.id)}
                  <div class="server-player-row server-whitelist-row"><span>{player.username}</span>
                    <button class="quiet-button small-button destructive-button record-action" type="button"
                            data-action="server.whitelist.remove" data-fields={JSON.stringify({ serverId: selectedServer.id, playerUuid: player.id })}
                            data-confirm={`Remove ${player.username} from ${selectedServer.name}'s whitelist? This also revokes roles granting that access, which may remove other permissions.`}
                            aria-label={`Remove ${player.username} from the ${selectedServer.name} whitelist`} disabled={viewerMode}
                            onclick={(event) => runAction(event, "server.whitelist.remove", { serverId: selectedServer.id, playerUuid: player.id },
                              `Remove ${player.username} from ${selectedServer.name}'s whitelist? This also revokes roles granting that access, which may remove other permissions.`)}>Remove</button>
                  </div>
                {/each}
              {:else}<p class="muted">No whitelisted players.</p>{/if}
            </div>
          </section>
        </div>
      {/if}
      </div>
    </Panel>
  </div>
</Page>