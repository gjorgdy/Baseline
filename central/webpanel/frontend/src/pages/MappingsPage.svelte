<script lang="ts">
  import { tick } from "svelte";
  import DataTable from "../components/DataTable.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";
  import ResourceTableActions from "../components/ResourceTableActions.svelte";
  import ActionForm from "../components/ActionForm.svelte";

  let { active, channels, roles, viewerMode, channelDraftOpen, roleDraftOpen,
    onRecordAction, onStartDraft, onCancelDraft } = $props<{
    active: boolean;
    channels: any[];
    roles: any[];
    viewerMode: boolean;
    channelDraftOpen: boolean;
    roleDraftOpen: boolean;
    onRecordAction: (action: string, fields: Record<string, string>, confirmation?: string) => void;
    onStartDraft: (kind: string, visible: boolean) => void;
    onCancelDraft: (kind: string) => void;
  }>();
  let channelSearch = $state("");
  let roleSearch = $state("");
  let editValues = $state<Record<string, string>>({});

  const filteredChannels = $derived(channels.filter(mapping =>
    [mapping.baselineChannel, mapping.discordChannelId].join(" ").toLowerCase().includes(channelSearch.toLowerCase())));
  const filteredRoles = $derived(roles.filter(mapping =>
    [mapping.baselineRole, mapping.discordRoleId].join(" ").toLowerCase().includes(roleSearch.toLowerCase())));

  function formId(kind: string, source: string) {
    return `mapping-edit-${kind}-${encodeURIComponent(source)}`;
  }

  function valueFor(key: string, initialValue: unknown) {
    return editValues[key] ?? String(initialValue ?? "");
  }

  function updateEditValue(key: string, event: Event) {
    editValues = { ...editValues, [key]: (event.currentTarget as HTMLInputElement).value };
  }

  function unlink(event: MouseEvent, kind: string, source: string) {
    event.stopPropagation();
    const action = kind === "channel" ? "discord.channel.unlink" : "discord.role.unlink";
    const field = kind === "channel" ? "baselineChannel" : "baselineRole";
    onRecordAction(action, { [field]: source }, `Remove the mapping for ${source}?`);
  }

  function cancelDraft(event: MouseEvent, kind: string) {
    event.stopPropagation();
    onCancelDraft(`${kind}-mapping`);
  }

  async function createDraft(kind: string) {
    if (viewerMode) return;
    onStartDraft(`${kind}-mapping`, true);
    await tick();
    document.querySelector<HTMLElement>(`[data-draft-kind="${kind}-mapping"] input:not([type=hidden])`)?.focus();
  }
</script>

<Page viewId="view-discord" title="Mappings" {active}>
  <div class="resource-grid single-resource-grid">
    <div class="discord-mapping-list">
      <Panel title="Channel mappings" titleId="channel-mappings-title">
        {#snippet actions()}
          <ResourceTableActions searchTarget="#channel-mappings" searchPlaceholder="Search channel mappings" searchLabel="Search channel mappings" createResource="channel-mapping" createLabel="Create mapping" searchValue={channelSearch} onSearch={(value) => channelSearch = value} onCreate={() => createDraft("channel")} createDisabled={viewerMode} createHidden={viewerMode} />
        {/snippet}
        <DataTable tableClass="discord-mapping-table">
          {#snippet header()}
            <tr><th>Channel</th><th>Discord channel ID</th><th data-actions-column hidden={viewerMode}>Actions</th></tr>
          {/snippet}
          <tbody id="channel-mappings">
            {#if filteredChannels.length}
              {#each filteredChannels as mapping (mapping.baselineChannel)}
                {@const editId = formId("channel", mapping.baselineChannel)}
                <tr><td class="account-id">{mapping.baselineChannel}</td>
                  <td><input class="resource-edit-input" type="text" name="discordChannelId" form={editId}
                             value={valueFor(`${mapping.baselineChannel}:discordChannelId`, mapping.discordChannelId)}
                             data-initial-value={mapping.discordChannelId} aria-label="Discord channel ID" required disabled={viewerMode}
                             oninput={(event) => updateEditValue(`${mapping.baselineChannel}:discordChannelId`, event)}></td>
                  <td hidden={viewerMode}><div class="resource-actions">
                    <ActionForm id={editId} className="resource-edit-form" action="discord.channel.link"><input type="hidden" name="baselineChannel" value={mapping.baselineChannel}><button class="small-button" type="submit">Save</button></ActionForm>
                    <button class="quiet-button small-button record-action" type="button" data-action="discord.channel.unlink" data-fields={JSON.stringify({ baselineChannel: mapping.baselineChannel })} data-confirm={`Remove the mapping for ${mapping.baselineChannel}?`} disabled={viewerMode} hidden={viewerMode} onclick={(event) => unlink(event, "channel", mapping.baselineChannel)}>Unlink</button>
                  </div></td>
                </tr>
              {/each}
            {:else if channelSearch}
              <tr><td colspan="3" class="muted">No matching channel mappings.</td></tr>
            {:else if !channelDraftOpen}
              <tr><td colspan="3" class="muted">No channel mappings configured.</td></tr>
            {/if}
            {#if channelDraftOpen && !viewerMode}
              {@const createId = "channel-mapping-create-draft"}
              <tr class="draft-row">
                <td><input class="resource-edit-input" type="text" name="baselineChannel" form={createId} aria-label="Channel" list="channel-options" required></td>
                <td><input class="resource-edit-input" type="text" name="discordChannelId" form={createId} aria-label="Discord channel ID" required></td>
                <td><div class="resource-actions"><ActionForm id={createId} className="resource-edit-form" action="discord.channel.link" draftKind="channel-mapping"><button class="small-button" type="submit">Create</button></ActionForm><button class="quiet-button small-button" type="button" data-cancel-draft="channel-mapping" onclick={(event) => cancelDraft(event, "channel")}>Cancel</button></div></td>
              </tr>
            {/if}
          </tbody>
        </DataTable>
      </Panel>
      <Panel title="Role mappings" titleId="role-mappings-title">
        {#snippet actions()}
          <ResourceTableActions searchTarget="#discord-role-mappings" searchPlaceholder="Search role mappings" searchLabel="Search role mappings" createResource="role-mapping" createLabel="Create mapping" searchValue={roleSearch} onSearch={(value) => roleSearch = value} onCreate={() => createDraft("role")} createDisabled={viewerMode} createHidden={viewerMode} />
        {/snippet}
        <DataTable tableClass="discord-mapping-table">
          {#snippet header()}
            <tr><th>Role</th><th>Discord role ID</th><th data-actions-column hidden={viewerMode}>Actions</th></tr>
          {/snippet}
          <tbody id="discord-role-mappings">
            {#if filteredRoles.length}
              {#each filteredRoles as mapping (mapping.baselineRole)}
                {@const editId = formId("role", mapping.baselineRole)}
                <tr><td class="account-id">{mapping.baselineRole}</td>
                  <td><input class="resource-edit-input" type="text" name="discordRoleId" form={editId}
                             value={valueFor(`${mapping.baselineRole}:discordRoleId`, mapping.discordRoleId)}
                             data-initial-value={mapping.discordRoleId} aria-label="Discord role ID" required disabled={viewerMode}
                             oninput={(event) => updateEditValue(`${mapping.baselineRole}:discordRoleId`, event)}></td>
                  <td hidden={viewerMode}><div class="resource-actions">
                    <ActionForm id={editId} className="resource-edit-form" action="discord.role.link"><input type="hidden" name="baselineRole" value={mapping.baselineRole}><button class="small-button" type="submit">Save</button></ActionForm>
                    <button class="quiet-button small-button record-action" type="button" data-action="discord.role.unlink" data-fields={JSON.stringify({ baselineRole: mapping.baselineRole })} data-confirm={`Remove the mapping for ${mapping.baselineRole}?`} disabled={viewerMode} hidden={viewerMode} onclick={(event) => unlink(event, "role", mapping.baselineRole)}>Unlink</button>
                  </div></td>
                </tr>
              {/each}
            {:else if roleSearch}
              <tr><td colspan="3" class="muted">No matching role mappings.</td></tr>
            {:else if !roleDraftOpen}
              <tr><td colspan="3" class="muted">No role mappings configured.</td></tr>
            {/if}
            {#if roleDraftOpen && !viewerMode}
              {@const createId = "role-mapping-create-draft"}
              <tr class="draft-row">
                <td><input class="resource-edit-input" type="text" name="baselineRole" form={createId} aria-label="Role" list="role-options" required></td>
                <td><input class="resource-edit-input" type="text" name="discordRoleId" form={createId} aria-label="Discord role ID" required></td>
                <td><div class="resource-actions"><ActionForm id={createId} className="resource-edit-form" action="discord.role.link" draftKind="role-mapping"><button class="small-button" type="submit">Create</button></ActionForm><button class="quiet-button small-button" type="button" data-cancel-draft="role-mapping" onclick={(event) => cancelDraft(event, "role")}>Cancel</button></div></td>
              </tr>
            {/if}
          </tbody>
        </DataTable>
      </Panel>
    </div>
  </div>
</Page>