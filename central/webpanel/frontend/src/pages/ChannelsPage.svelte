<script lang="ts">
  import { tick } from "svelte";
  import DataTable from "../components/DataTable.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";
  import ResourceTableActions from "../components/ResourceTableActions.svelte";
  import ActionForm from "../components/ActionForm.svelte";

  let { active, channels, servers, centralServerId, centralServerName, viewerMode, draftOpen,
    onRecordAction, onStartDraft, onCancelDraft } = $props<{
    active: boolean;
    channels: any[];
    servers: any[];
    centralServerId: string;
    centralServerName: string;
    viewerMode: boolean;
    draftOpen: boolean;
    onRecordAction: (action: string, fields: Record<string, string>, confirmation?: string) => void;
    onStartDraft: () => void;
    onCancelDraft: () => void;
  }>();
  let search = $state("");
  let editValues = $state<Record<string, string>>({});

  const filteredChannels = $derived(channels.filter(channel =>
    [channel.reference, channel.channelId, channel.displayName, channel.serverId]
      .join(" ").toLowerCase().includes(search.toLowerCase())));
  const serverScopes = $derived([{ id: centralServerId, name: centralServerName }, ...servers]);

  function scopeLabel(serverId: string | null) {
    const scope = serverId || centralServerId;
    const server = serverScopes.find(candidate => candidate.id === scope);
    return server ? `${server.name} (${server.id})` : `${scope} (${scope})`;
  }

  function formId(channel: any) {
    return `channel-edit-${encodeURIComponent(channel.reference)}`;
  }

  function valueFor(key: string, initialValue: unknown) {
    return editValues[key] ?? String(initialValue ?? "");
  }

  function updateEditValue(key: string, event: Event) {
    editValues = { ...editValues, [key]: (event.currentTarget as HTMLInputElement).value };
  }

  function runDelete(event: MouseEvent, channel: any) {
    event.stopPropagation();
    onRecordAction("channel.delete", { serverId: channel.serverId || centralServerId, channelId: channel.channelId },
      `Delete channel ${channel.reference}?`);
  }

  function cancelDraft(event: MouseEvent) {
    event.stopPropagation();
    onCancelDraft();
  }

  async function createDraft() {
    if (viewerMode) return;
    onStartDraft();
    await tick();
    document.querySelector<HTMLElement>('[data-draft-kind="channel"] select')?.focus();
  }

  function setSearch(value: string) {
    search = value;
  }
</script>

<Page viewId="view-channels" title="Channels" {active}>
  <div class="resource-grid single-resource-grid">
    <Panel title="Channels" titleId="channels-title">
      {#snippet actions()}
        <ResourceTableActions searchTarget="#channels" searchPlaceholder="Search channels" searchLabel="Search channels" createResource="channel" createLabel="Create channel" searchValue={search} onSearch={setSearch} onCreate={createDraft} createDisabled={viewerMode} createHidden={viewerMode} />
      {/snippet}
      <DataTable tableClass="scope-resource-table">
        {#snippet header()}
          <tr><th>Scope</th><th>Channel ID</th><th>Display name</th><th data-actions-column hidden={viewerMode}>Actions</th></tr>
        {/snippet}
        <tbody id="channels">
          {#if filteredChannels.length}
            {#each filteredChannels as channel (channel.reference)}
            {@const editId = formId(channel)}
            {@const scope = channel.serverId || centralServerId}
            <tr>
              <td class="account-id">{scopeLabel(scope)}</td>
              <td class="account-id">{channel.channelId}</td>
              <td><input class="resource-edit-input" type="text" name="displayName" form={editId}
                         value={valueFor(`${channel.reference}:displayName`, channel.displayName)}
                         data-initial-value={channel.displayName || ""} aria-label="Channel display name" maxlength="257" required disabled={viewerMode}
                         oninput={(event) => updateEditValue(`${channel.reference}:displayName`, event)}></td>
              <td hidden={viewerMode}><div class="resource-actions">
                <ActionForm id={editId} className="resource-edit-form" action="channel.update">
                  <input type="hidden" name="serverId" value={scope}><input type="hidden" name="channelId" value={channel.channelId}>
                  <button class="small-button" type="submit">Save</button>
                </ActionForm>
                <button class="quiet-button small-button destructive-button record-action" type="button" data-action="channel.delete"
                        data-fields={JSON.stringify({ serverId: scope, channelId: channel.channelId })} data-confirm={`Delete channel ${channel.reference}?`}
                        disabled={viewerMode} hidden={viewerMode} onclick={(event) => runDelete(event, channel)}>Delete</button>
              </div></td>
            </tr>
            {/each}
          {:else if search}
            <tr><td colspan="4" class="muted">No matching channels.</td></tr>
          {:else if !draftOpen}
            <tr><td colspan="4" class="muted">No channels have been registered.</td></tr>
          {/if}
          {#if draftOpen && !viewerMode}
            {@const newChannelFormId = "channel-create-draft"}
            <tr class="draft-row">
              <td><select class="resource-edit-input" name="serverId" form={newChannelFormId} required aria-label="Channel server scope">
                {#each serverScopes as server (server.id)}<option value={server.id}>{server.name} ({server.id})</option>{/each}
              </select></td>
              <td><input class="resource-edit-input" type="text" name="channelId" form={newChannelFormId} aria-label="Channel ID" pattern="[a-z0-9]+([a-z0-9_-]*[a-z0-9]+)?" maxlength="128" required></td>
              <td><input class="resource-edit-input" type="text" name="displayName" form={newChannelFormId} aria-label="Channel display name" maxlength="257"></td>
              <td><div class="resource-actions"><ActionForm id={newChannelFormId} className="resource-edit-form" action="channel.create" draftKind="channel"><button class="small-button" type="submit">Create</button></ActionForm><button class="quiet-button small-button" type="button" data-cancel-draft="channel" onclick={cancelDraft}>Cancel</button></div></td>
            </tr>
          {/if}
        </tbody>
      </DataTable>
    </Panel>
  </div>
</Page>